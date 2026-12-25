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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.flowrunner.api.ApiCatalogController;
import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.DimensionPathResolver;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Covers {@link ApiCatalog}: operations are found by words, described with their references resolved, even when a
 * schema contains itself, and paths without a document or unknown operations are reported.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.config.location=classpath:/flow-test-execution.yaml")
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class ApiCatalogTests {

    private static final Map<String, String> CUSTOMER = Map.of("application", "customer");

    private final ApiCatalog apiCatalog;
    private final ApiCatalogController controller;
    private final DimensionPathResolver pathResolver;

    @LocalServerPort
    private int port;

    private DimensionPath path;

    @BeforeEach
    void documentThisApplication() {
        path = pathResolver.resolve(CUSTOMER);
        path.instances().get(1).getMetadata()
                .put(ApiCatalog.URL, "http://localhost:%d/openapi-test.json".formatted(port));
    }

    @Test
    void operationsAreFoundByWords() {
        assertThat(controller.search(CUSTOMER, "")).hasSize(2);
        assertThat(controller.search(CUSTOMER, "ORDER create"))
                .extracting(ApiOperation::id)
                .containsExactly("POST /orders");
        assertThat(controller.search(CUSTOMER, "invoice")).isEmpty();
        assertThat(apiCatalog.refresh(path)).isEqualTo(2);
    }

    @Test
    void operationIsDescribedWithItsReferences() {
        ApiOperation operation = apiCatalog.get(path, "getOrder");

        assertThat(operation.parameters()).isEqualTo(List.of(
                new ApiOperation.Parameter("id", "path", true, "string"),
                new ApiOperation.Parameter("expand", "query", false, "boolean")));
        assertThat(operation.requestBody()).isEmpty();
        JsonNode schema = operation.response().get("application/json");
        assertThat(schema.at("/properties/customer/properties/name/type").asString()).isEqualTo("string");
        assertThat(schema.at("/properties/parent/$ref").asString()).isEqualTo("#/components/schemas/Order");
    }

    @Test
    void missingDocumentAndOperationAreReported() {
        DimensionPath backoffice = pathResolver.resolve(Map.of("application", "backoffice"));

        assertThatThrownBy(() -> apiCatalog.search(backoffice, ""))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageStartingWith("No attribute 'openapi-url' on");
        assertThatThrownBy(() -> apiCatalog.get(path, "nope")).hasMessage("Unknown operation 'nope'");
    }
}
