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
package dev.flowrunner.catalog;

import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.properties.HttpProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Operations of the API behind a dimension path, read from the OpenAPI document its attribute {@code openapi-url}
 * points to. A document is read once, until it is refreshed.
 */
@Service
@RequiredArgsConstructor
public class ApiCatalog {

    public static final String URL = "openapi-url";

    private final OpenApiReader openApiReader;
    private final HttpProperties httpProperties;
    private final JsonMapper jsonMapper;
    private final Map<String, List<ApiOperation>> operationsByUrl = new ConcurrentHashMap<>();

    /**
     * Finds the operations containing every word of the keyword, or all of them when it is blank.
     */
    public List<ApiOperation> search(DimensionPath path, String keyword) {
        List<String> words = Stream.of(keyword.toLowerCase(Locale.ROOT).split("\\s+"))
                .filter(word -> !word.isEmpty())
                .toList();
        return operationsOf(path).stream()
                .filter(operation -> words.stream().allMatch(textOf(operation)::contains))
                .toList();
    }

    public ApiOperation get(DimensionPath path, String id) {
        return operationsOf(path).stream()
                .filter(operation -> operation.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("Unknown operation '%s'".formatted(id)));
    }

    /**
     * Reads the document again, and returns how many operations it has. A failure keeps the former ones.
     */
    public int refresh(DimensionPath path) {
        String url = urlOf(path);
        List<ApiOperation> operations = read(url);
        operationsByUrl.put(url, operations);
        return operations.size();
    }

    private List<ApiOperation> operationsOf(DimensionPath path) {
        return operationsByUrl.computeIfAbsent(urlOf(path), this::read);
    }

    private List<ApiOperation> read(String url) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(httpProperties.connectTimeout())
                .build());
        requestFactory.setReadTimeout(httpProperties.readTimeout());
        String document = RestClient.builder()
                .requestFactory(requestFactory)
                .build()
                .get()
                .uri(URI.create(url))
                .retrieve()
                .requiredBody(String.class);
        return openApiReader.read(jsonMapper.readTree(document));
    }

    private static String urlOf(DimensionPath path) {
        return path.attribute(URL).orElseThrow(() -> new NoSuchElementException(
                "No attribute '%s' on '%s'".formatted(URL, path)));
    }

    private static String textOf(ApiOperation operation) {
        return String.join(" ",
                        operation.id(),
                        operation.method(),
                        operation.path(),
                        operation.summary(),
                        operation.description(),
                        String.join(" ", operation.tags()))
                .toLowerCase(Locale.ROOT);
    }
}
