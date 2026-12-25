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

import dev.flowrunner.logger.FlowExecutionLogger;
import io.restassured.response.Response;
import lombok.Builder;
import lombok.Singular;
import org.springframework.http.HttpMethod;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A request sent in the session of the running flow. Obtained from {@link FlowRequestFactory#request()}:
 *
 * <pre>
 * factory.request().path("/users").queryParam("size", 20).build().getAsList(User.class);
 * </pre>
 *
 * {@code jsonPointer} selects the part of a JSON response to read, e.g. {@code /data/items}.
 * Any status below 400 is accepted, unless {@code expectedStatuses} are given. Otherwise the call fails.
 */
@Builder(toBuilder = true)
public record FlowRequest(
        FlowRequestFactory factory,
        String method,
        String path,
        @Singular Map<String, Object> queryParams,
        @Singular Map<String, String> headers,
        @Singular Map<String, String> formParams,
        @Singular Map<String, Object> parts,
        Object payload,
        String contentType,
        @Singular("expectedStatus") Set<Integer> expectedStatuses,
        String jsonPointer) {

    /**
     * Completed by Lombok. Declared here because Javadoc reads the sources without Lombok, and doesn't know it otherwise.
     */
    public static class FlowRequestBuilder {
    }

    public Response execute() {
        return factory.send(this);
    }

    public Response get() {
        return send(HttpMethod.GET);
    }

    public Response post() {
        return send(HttpMethod.POST);
    }

    public Response put() {
        return send(HttpMethod.PUT);
    }

    public Response patch() {
        return send(HttpMethod.PATCH);
    }

    public Response delete() {
        return send(HttpMethod.DELETE);
    }

    public JsonNode getAsJson() {
        return factory.read(get(), jsonPointer);
    }

    public <T> T getAs(Class<T> type) {
        return factory.convert(getAsJson(), type);
    }

    public <T> List<T> getAsList(Class<T> type) {
        return factory.convertList(getAsJson(), type);
    }

    public JsonNode postForJson() {
        return factory.read(post(), jsonPointer);
    }

    public <T> T postFor(Class<T> type) {
        return factory.convert(postForJson(), type);
    }

    /**
     * Sends the request once per page, until one is empty or shorter than the first, and returns the items of all of
     * them. The items of a page are the array at the JSON pointer.
     */
    public <T> List<T> getAllPages(Paging paging, Class<T> type) {
        List<T> items = new ArrayList<>();
        List<T> previous = List.of();
        int fullPage = 0;
        for (int index = 0; index < paging.maxPages(); index++) {
            List<T> page = toBuilder()
                    .queryParam(paging.pageParameter(), paging.firstPage() + index)
                    .queryParam(paging.sizeParameter(), paging.pageSize())
                    .build()
                    .readList(type);
            if (page.isEmpty()) {
                return items;
            }
            if (page.equals(previous)) {
                FlowExecutionLogger.warn("The API returned the same page twice: check the parameter '%s'"
                        .formatted(paging.pageParameter()));
                return items;
            }
            items.addAll(page);
            fullPage = Math.max(fullPage, page.size());
            if (page.size() < fullPage) {
                return items;
            }
            previous = page;
        }
        FlowExecutionLogger.warn("Stopped after %d pages, there may be more".formatted(paging.maxPages()));
        return items;
    }

    private <T> List<T> readList(Class<T> type) {
        JsonNode page = factory.read(execute(), jsonPointer);
        if (!page.isArray()) {
            throw new IllegalStateException("The page holds no array at '%s'"
                    .formatted(Objects.requireNonNullElse(jsonPointer, "")));
        }
        return factory.convertList(page, type);
    }

    private Response send(HttpMethod httpMethod) {
        return toBuilder().method(httpMethod.name()).build().execute();
    }
}
