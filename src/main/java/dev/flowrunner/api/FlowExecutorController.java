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
package dev.flowrunner.api;

import dev.flowrunner.execution.FlowExecution;
import dev.flowrunner.logger.FlowExecutionLogger;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import tools.jackson.databind.JsonNode;

import java.util.Map;

/**
 * Runs flows and single requests, streaming their log. Dimension values are sent as one query parameter per dimension,
 * e.g. {@code POST /flow/executor/handle?type=authentication&environment=dev&application=customer}.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/flow/executor")
public class FlowExecutorController {

    /** Response header carrying the identifier to cancel the execution with. */
    public static final String EXECUTION_ID = "X-Execution-Id";

    private final FlowExecutorService flowExecutorService;

    @PostMapping(value = "/handle", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<FlowExecutionLogger.LogEntry>> handle(
            @RequestParam String type,
            @RequestParam Map<String, String> parameters,
            @RequestBody(required = false) Map<String, String> input) {
        return stream(flowExecutorService.runFlow(type, parameters, input));
    }

    @PostMapping(value = "/run-all-flows", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<FlowExecutionLogger.LogEntry>> runAllFlows(
            @RequestParam Map<String, String> parameters) {
        return stream(flowExecutorService.runAllFlows(parameters));
    }

    @PostMapping(value = "/handle-api", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<FlowExecutionLogger.LogEntry>> handleApi(
            @RequestParam String path,
            @RequestParam String method,
            @RequestParam(defaultValue = "false") boolean authenticated,
            @RequestParam Map<String, String> parameters,
            @RequestBody(required = false) JsonNode payload) {
        return stream(flowExecutorService.sendRequest(parameters, method, path, authenticated, payload));
    }

    @PostMapping(value = "/handle-curl", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<FlowExecutionLogger.LogEntry>> handleCurl(@RequestParam String curlHash) {
        return stream(flowExecutorService.replayRequest(curlHash));
    }

    @PostMapping("/cancel")
    public ResponseEntity<Void> cancel(@RequestParam String executionId) {
        flowExecutorService.cancel(executionId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/update-configuration", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Void> updateConfiguration(
            @RequestParam String username,
            @RequestParam String password,
            @RequestParam Map<String, String> parameters) {
        flowExecutorService.switchUser(parameters, username, password);
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<Flux<FlowExecutionLogger.LogEntry>> stream(FlowExecution execution) {
        return ResponseEntity.ok().header(EXECUTION_ID, execution.getId()).body(execution.stream());
    }
}
