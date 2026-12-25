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

import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

/**
 * Operation of an OpenAPI document.
 *
 * @param id          its operationId, or its method and path when it has none
 * @param requestBody schema of the JSON body by content type, with its references resolved
 * @param response    schema of the successful response by content type, with its references resolved
 */
public record ApiOperation(
        String id,
        String method,
        String path,
        String summary,
        String description,
        List<String> tags,
        List<Parameter> parameters,
        Map<String, JsonNode> requestBody,
        Map<String, JsonNode> response) {

    public record Parameter(String name, String in, boolean required, String type) {
    }
}
