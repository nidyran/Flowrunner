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

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads the operations of an OpenAPI 3 document.
 */
@Component
public class OpenApiReader {

    private static final List<String> METHODS = List.of("get", "post", "put", "patch", "delete", "head", "options");
    private static final String REFERENCE = "$ref";
    private static final int MAX_DEPTH = 12;

    public List<ApiOperation> read(JsonNode document) {
        List<ApiOperation> operations = new ArrayList<>();
        document.path("paths").properties().forEach(path -> METHODS.stream()
                .filter(method -> path.getValue().path(method).isObject())
                .map(method -> toOperation(document, path.getKey(), path.getValue(), method))
                .forEach(operations::add));
        return List.copyOf(operations);
    }

    private ApiOperation toOperation(JsonNode document, String path, JsonNode pathItem, String method) {
        JsonNode operation = pathItem.path(method);
        String verb = method.toUpperCase(Locale.ROOT);
        List<String> tags = new ArrayList<>();
        operation.path("tags").forEach(tag -> tags.add(tag.asString("")));
        return new ApiOperation(
                operation.path("operationId").asString("%s %s".formatted(verb, path)),
                verb,
                path,
                operation.path("summary").asString(""),
                operation.path("description").asString(""),
                tags,
                parametersOf(document, pathItem, operation),
                schemasOf(document, operation.path("requestBody")),
                schemasOf(document, successOf(operation.path("responses"))));
    }

    /**
     * Parameters of the operation win over those shared by its path.
     */
    private List<ApiOperation.Parameter> parametersOf(JsonNode document, JsonNode pathItem, JsonNode operation) {
        Map<String, ApiOperation.Parameter> parameters = new LinkedHashMap<>();
        for (JsonNode owner : List.of(pathItem, operation)) {
            for (JsonNode reference : owner.path("parameters")) {
                JsonNode parameter = follow(document, reference);
                String name = parameter.path("name").asString("");
                String in = parameter.path("in").asString("");
                parameters.put("%s:%s".formatted(in, name), new ApiOperation.Parameter(
                        name,
                        in,
                        parameter.path("required").asBoolean(false),
                        follow(document, parameter.path("schema")).path("type").asString("")));
            }
        }
        return List.copyOf(parameters.values());
    }

    private JsonNode successOf(JsonNode responses) {
        return responses.properties().stream()
                .filter(response -> response.getKey().startsWith("2"))
                .min(Map.Entry.comparingByKey())
                .map(Map.Entry::getValue)
                .orElseGet(JsonNodeFactory.instance::objectNode);
    }

    private Map<String, JsonNode> schemasOf(JsonNode document, JsonNode reference) {
        Map<String, JsonNode> schemas = new LinkedHashMap<>();
        follow(document, reference).path("content").properties().forEach(content ->
                schemas.put(content.getKey(), resolve(document, content.getValue().path("schema"), Set.of(), 0)));
        return schemas;
    }

    /**
     * Copies a schema with its references replaced by what they point to, except those that lead back to themselves.
     */
    private JsonNode resolve(JsonNode document, JsonNode node, Set<String> parents, int depth) {
        String reference = node.path(REFERENCE).asString("");
        if (!reference.isEmpty()) {
            if (parents.contains(reference) || depth > MAX_DEPTH) {
                return node;
            }
            Set<String> references = new LinkedHashSet<>(parents);
            references.add(reference);
            return resolve(document, follow(document, node), references, depth + 1);
        }
        if (node.isObject()) {
            ObjectNode copy = JsonNodeFactory.instance.objectNode();
            node.properties().forEach(property ->
                    copy.set(property.getKey(), resolve(document, property.getValue(), parents, depth)));
            return copy;
        }
        if (node.isArray()) {
            ArrayNode copy = JsonNodeFactory.instance.arrayNode();
            node.forEach(item -> copy.add(resolve(document, item, parents, depth)));
            return copy;
        }
        return node;
    }

    /**
     * Only references inside the document are followed.
     */
    private JsonNode follow(JsonNode document, JsonNode node) {
        String reference = node.path(REFERENCE).asString("");
        if (reference.startsWith("#/")) {
            return document.at(reference.substring(1));
        }
        return node;
    }
}
