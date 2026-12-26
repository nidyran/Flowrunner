/*
 * Copyright (c) 2026 Nidhal Ben Yarou
 * 
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 * 
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 * 
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 * 
 */
package dev.flowrunner.http;

import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.ExecutionContext;
import dev.flowrunner.execution.ExecutionState;
import dev.flowrunner.execution.SessionManager;
import dev.flowrunner.logger.FlowExecutionLogger;
import dev.flowrunner.logger.SecretMasker;
import dev.flowrunner.properties.HttpProperties;
import io.restassured.RestAssured;
import io.restassured.config.HttpClientConfig;
import io.restassured.config.RestAssuredConfig;
import io.restassured.config.SSLConfig;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.MultiPartSpecification;
import io.restassured.specification.RequestSpecification;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.Strings;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Creates and sends the requests of the running flow: they go to the {@code base-uri} of its current dimension path,
 * with the cookies and access token of its current session, and are logged.
 */
@Component
@RequiredArgsConstructor
public class FlowRequestFactory {

    private final HttpProperties httpProperties;
    private final ObjectProvider<FlowFilter> filters;
    private final ObjectProvider<RequestCustomizer> customizers;
    private final RequestReplayStore replayStore;
    private final SecretMasker secretMasker;
    private final JsonMapper jsonMapper;
    private final SessionManager sessionManager;
    private final ApplicationEventPublisher eventPublisher;

    public FlowRequest.FlowRequestBuilder request() {
        return FlowRequest.builder().factory(this).method("GET").path("");
    }

    Response send(FlowRequest request) {
        Response response = exchange(request);
        if (isLoginRefused(request, response) && sessionManager.renew()) {
            response = exchange(request);
        }
        verifyStatus(request, response);
        return response;
    }

    private Response exchange(FlowRequest request) {
        ExecutionState state = ExecutionContext.current().getState();
        RequestSpecification specification = specification(request, state);
        Response response = specification.request(request.method(), request.path());
        eventPublisher.publishEvent(new ResponseReceivedEvent(
                state.getPath(), request.method(), response.statusCode(), response.time()));
        return response;
    }

    /**
     * Whether the session was turned away, rather than a login of the request itself or a status the flow expects.
     */
    private static boolean isLoginRefused(FlowRequest request, Response response) {
        return response.statusCode() == HttpStatus.UNAUTHORIZED.value()
                && !request.expectedStatuses().contains(response.statusCode())
                && !request.headers().containsKey(HttpHeaders.AUTHORIZATION);
    }

    JsonNode read(Response response, String jsonPointer) {
        return jsonMapper.readTree(response.asString()).at(Objects.requireNonNullElse(jsonPointer, ""));
    }

    <T> T convert(JsonNode node, Class<T> type) {
        return jsonMapper.convertValue(node, type);
    }

    <T> List<T> convertList(JsonNode node, Class<T> type) {
        return jsonMapper.convertValue(node, jsonMapper.getTypeFactory().constructCollectionType(List.class, type));
    }

    private RequestSpecification specification(FlowRequest request, ExecutionState state) {
        RequestSpecification specification = RestAssured.given()
                .config(config())
                .baseUri(baseUri(request, state))
                .accept(ContentType.JSON)
                .contentType(Optional.ofNullable(request.contentType()).orElseGet(() -> defaultContentType(request)))
                .queryParams(request.queryParams())
                .headers(request.headers())
                .filter(state.getCookieFilter());
        if (state.getAccessToken() != null && !request.headers().containsKey(HttpHeaders.AUTHORIZATION)) {
            specification.header(HttpHeaders.AUTHORIZATION, "Bearer " + state.getAccessToken());
        }
        addBody(request, specification);
        customizers.orderedStream().forEach(customizer -> customizer.customize(state, specification));
        filters.orderedStream()
                .filter(filter -> filter.supports(state.getPath()))
                .forEach(specification::filter);
        specification.filter(new RequestDetailsFilter(request, state, replayStore, secretMasker));
        specification.filters(FlowExecutionLogger.getLogFilters());
        return specification;
    }

    private String defaultContentType(FlowRequest request) {
        if (!request.parts().isEmpty()) {
            return ContentType.MULTIPART.toString();
        }
        if (!request.formParams().isEmpty()) {
            return ContentType.URLENC.toString();
        }
        return ContentType.JSON.toString();
    }

    private void addBody(FlowRequest request, RequestSpecification specification) {
        specification.formParams(request.formParams());
        request.parts().forEach((name, part) -> {
            if (part instanceof MultiPartSpecification multiPart) {
                specification.multiPart(multiPart);
            } else if (part instanceof FilePart file) {
                specification.multiPart(name, file.fileName(), file.content(), file.contentType());
            } else {
                specification.multiPart(name, part);
            }
        });
        switch (request.payload()) {
            case null -> {
            }
            case String text -> specification.body(text);
            case byte[] bytes -> specification.body(bytes);
            default -> specification.body(jsonMapper.writeValueAsString(request.payload()));
        }
    }

    private String baseUri(FlowRequest request, ExecutionState state) {
        if (Strings.CI.startsWith(request.path(), "http://") || Strings.CI.startsWith(request.path(), "https://")) {
            return request.path();
        }
        return state.getPath().attribute(DimensionPath.BASE_URI).orElseThrow(() -> new IllegalStateException(
                "Missing attribute '%s' on '%s'".formatted(DimensionPath.BASE_URI, state.getPath())));
    }

    private RestAssuredConfig config() {
        RestAssuredConfig config = RestAssuredConfig.config().httpClient(HttpClientConfig.httpClientConfig()
                .connectTimeout(httpProperties.connectTimeout())
                .readTimeout(httpProperties.readTimeout()));
        if (httpProperties.relaxedHttps()) {
            return config.sslConfig(SSLConfig.sslConfig().relaxedHTTPSValidation());
        }
        return config;
    }

    private void verifyStatus(FlowRequest request, Response response) {
        int status = response.statusCode();
        if (request.expectedStatuses().isEmpty()) {
            if (status >= 400) {
                throw new AssertionError("%s %s returned %d".formatted(request.method(), request.path(), status));
            }
        } else if (!request.expectedStatuses().contains(status)) {
            throw new AssertionError("%s %s returned %d instead of %s"
                    .formatted(request.method(), request.path(), status, request.expectedStatuses()));
        }
    }
}
