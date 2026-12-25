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

import dev.flowrunner.catalog.ApiCatalog;
import dev.flowrunner.catalog.ApiOperation;
import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.DimensionPathResolver;
import dev.flowrunner.execution.FlowExecution;
import dev.flowrunner.execution.FlowExecutionRegistry;
import dev.flowrunner.execution.FlowExecutor;
import dev.flowrunner.handlers.FlowRunnerHandler;
import dev.flowrunner.http.RequestRunner;
import dev.flowrunner.logger.FlowExecutionLogger;
import dev.flowrunner.logger.FlowExecutionLogger.LogEntryType;
import dev.flowrunner.properties.FlowDimension;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import tools.jackson.databind.JsonNode;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@Service
@RequiredArgsConstructor
public class FlowExecutorService {

    private final DimensionPathResolver pathResolver;
    private final FlowExecutor flowExecutor;
    private final FlowExecutionRegistry executionRegistry;
    private final RequestRunner requestRunner;
    private final ApiCatalog apiCatalog;

    public FlowExecution runFlow(String type, Map<String, String> parameters, Map<String, String> input) {
        return flowExecutor.start(type, resolve(parameters), withoutNulls(input));
    }

    public FlowExecution runFlow(FlowRunnerHandler flow, Map<String, String> parameters, Map<String, String> input) {
        return flowExecutor.start(flow, resolve(parameters), withoutNulls(input));
    }

    public FlowExecution runAllFlows(Map<String, String> parameters) {
        return flowExecutor.startAll(resolve(parameters));
    }

    public FlowExecution sendRequest(
            Map<String, String> parameters, String method, String path, boolean authenticated, JsonNode payload) {
        return requestRunner.start(resolve(parameters), method, path, authenticated, bodyOf(method, payload));
    }

    public List<ApiOperation> searchOperations(Map<String, String> parameters, String keyword) {
        return apiCatalog.search(resolve(parameters), keyword);
    }

    public FlowExecution replayRequest(String id) {
        return requestRunner.replay(id);
    }

    public List<ExecutionStatus> listExecutions() {
        return executionRegistry.findAll().stream().map(ExecutionStatus::of).toList();
    }

    /**
     * What all executions log from now on, and what those in progress already did. Closing it stops none of them.
     */
    public Flux<FeedEntry> followAll() {
        return executionRegistry.follow().flatMap(
                execution -> execution.getLogger().getSink().asFlux()
                        .filter(entry -> entry.getKind() != LogEntryType.END_SECTION)
                        .map(entry -> FeedEntry.of(execution, entry)),
                Integer.MAX_VALUE);
    }

    public List<FlowExecutionLogger.LogEntry> findLog(String executionId) {
        return executionRegistry.find(executionId)
                .orElseThrow(() -> new NoSuchElementException("Unknown execution '%s'".formatted(executionId)))
                .getLogger()
                .snapshot();
    }

    public void cancel(String executionId) {
        executionRegistry.find(executionId)
                .orElseThrow(() -> new NoSuchElementException("Unknown execution '%s'".formatted(executionId)))
                .cancel();
    }

    /**
     * Changes the user of a path, until the application restarts.
     */
    public void switchUser(Map<String, String> parameters, String username, String password) {
        DimensionPath path = resolve(parameters);
        if (path.instances().isEmpty()) {
            throw new IllegalArgumentException("A user can only be set on a configured dimension");
        }
        Map<String, Object> metadata = new HashMap<>(path.instances().getLast().getMetadata());
        metadata.put(DimensionPath.USERNAME, username);
        metadata.put(DimensionPath.PASSWORD, password);
        path.instances().getLast().setMetadata(metadata);
    }

    private DimensionPath resolve(Map<String, String> parameters) {
        Map<String, String> values = new HashMap<>(parameters);
        values.keySet().removeAll(FlowDimension.RESERVED_KEYS);
        return pathResolver.resolve(values);
    }

    /**
     * The API tester always sends a body. An empty one is dropped for GET, which some servers otherwise reject.
     */
    private JsonNode bodyOf(String method, JsonNode payload) {
        if ("GET".equalsIgnoreCase(method) && payload != null && payload.isEmpty()) {
            return null;
        }
        return payload;
    }

    private Map<String, String> withoutNulls(Map<String, String> input) {
        Map<String, String> values = new HashMap<>();
        if (input != null) {
            values.putAll(input);
            values.values().removeIf(value -> value == null);
        }
        return values;
    }
}
