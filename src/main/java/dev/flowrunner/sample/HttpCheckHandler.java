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
package dev.flowrunner.sample;

import dev.flowrunner.handlers.DimensionPattern;
import dev.flowrunner.handlers.FlowRunnerHandler;
import dev.flowrunner.http.FlowRequestFactory;
import dev.flowrunner.logger.FlowExecutionLogger;
import io.restassured.response.Response;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Sample flow sending one request to the system behind the selected dimension path.
 */
@Component
@ConditionalOnBooleanProperty(name = "flowrunner.samples.enabled", matchIfMissing = true)
@RequiredArgsConstructor
public class HttpCheckHandler implements FlowRunnerHandler {

    private final FlowRequestFactory requestFactory;

    @Override
    public void run(Map<String, String> parameters) {
        Response response = requestFactory.request()
                .path(parameters.getOrDefault("path", "/"))
                .expectedStatus(Integer.valueOf(parameters.getOrDefault("status", "200")))
                .build()
                .get();
        FlowExecutionLogger.success("Answered with status %d in %d ms".formatted(response.statusCode(), response.time()));
    }

    @Override
    public String supportedDimensionsPattern() {
        return DimensionPattern.any().build();
    }

    @Override
    public String module() {
        return "Samples";
    }

    @Override
    public String description() {
        return "Calls a path of the target system and checks the status of its response.";
    }

    @Override
    public Map<String, String> getSupportedParameters() {
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("path", "Path to call (default /)");
        parameters.put("status", "Expected status (default 200)");
        return parameters;
    }
}
