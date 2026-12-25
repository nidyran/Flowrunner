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
package dev.flowrunner.mcp;

import dev.flowrunner.api.ExecutionStatus;
import dev.flowrunner.api.FlowExecutorService;
import dev.flowrunner.api.ScriptDraft;
import dev.flowrunner.api.ScriptService;
import dev.flowrunner.api.SessionService;
import dev.flowrunner.api.SessionSummary;
import dev.flowrunner.catalog.ApiCatalog;
import dev.flowrunner.catalog.ApiOperation;
import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.DimensionPathResolver;
import dev.flowrunner.execution.FlowExecution;
import dev.flowrunner.execution.FlowExecutionRegistry;
import dev.flowrunner.execution.FlowSupport;
import dev.flowrunner.handlers.FlowRunnerRegistry;
import dev.flowrunner.logger.FlowExecutionLogger.LogEntry;
import dev.flowrunner.logger.FlowExecutionLogger.LogEntryType;
import dev.flowrunner.report.ReportPage;
import dev.flowrunner.report.ReportService;
import dev.flowrunner.script.InvalidScriptException;
import dev.flowrunner.script.StoredScript;
import dev.flowrunner.stats.StatsService;
import dev.flowrunner.trace.TraceRequestCustomizer;
import dev.flowrunner.trace.TraceSpan;
import dev.flowrunner.trace.TraceStore;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * What AI agents can do over the Model Context Protocol, when its server is enabled.
 */
@Component
@RequiredArgsConstructor
public class FlowTools {

    private static final String DIMENSIONS =
            "Value of each dimension by its key, e.g. {\"environment\": \"dev\", \"application\": \"customer\"}. "
                    + "Dimensions left out take their default value.";

    private static final int MAX_OPERATIONS = 25;

    private final FlowRunnerRegistry flowRegistry;
    private final DimensionPathResolver pathResolver;
    private final FlowExecutorService flowExecutorService;
    private final FlowExecutionRegistry executionRegistry;
    private final ReportService reportService;
    private final ScriptService scriptService;
    private final ApiCatalog apiCatalog;
    private final TraceStore traceStore;
    private final StatsService statsService;
    private final SessionService sessionService;
    private final JsonMapper jsonMapper;

    @McpTool(name = "list-paths", description = "List the dimension paths flows can run on, e.g. dev.customer.web.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public List<Map<String, String>> listPaths() {
        return pathResolver.allPaths().stream().map(DimensionPath::keysByDimension).toList();
    }

    @McpTool(name = "list-flows", description = "List the flows that can run on a dimension path, with their parameters.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public List<FlowSummary> listFlows(@McpToolParam(description = DIMENSIONS) Map<String, String> dimensions) {
        DimensionPath path = pathResolver.resolve(dimensions);
        return flowRegistry.findAll().stream()
                .filter(flow -> FlowSupport.isSupported(flow, path))
                .map(FlowSummary::of)
                .toList();
    }

    @McpTool(name = "run-flow", description = "Start a flow and return at once. Poll flow-status with the returned "
            + "executionId until its status is no longer RUNNING, then read flow-logs.")
    public ExecutionStatus runFlow(
            @McpToolParam(description = "Type of the flow, as returned by list-flows.") String type,
            @McpToolParam(description = DIMENSIONS) Map<String, String> dimensions,
            @McpToolParam(description = "Parameters of the flow, by name.", required = false)
            Map<String, String> parameters) {
        return ExecutionStatus.of(flowExecutorService.runFlow(type, dimensions, parameters));
    }

    @McpTool(name = "list-executions", description = "Executions in progress and the latest finished ones, whoever "
            + "started them.", annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public List<ExecutionStatus> listExecutions() {
        return executionRegistry.findAll().stream().map(ExecutionStatus::of).toList();
    }

    @McpTool(name = "flow-status", description = "Status of an execution: RUNNING, SUCCEEDED, FAILED, SKIPPED or CANCELLED.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public ExecutionStatus flowStatus(@McpToolParam(description = "Returned by run-flow.") String executionId) {
        return ExecutionStatus.of(find(executionId));
    }

    @McpTool(name = "flow-logs", description = "Log entries of an execution, including the requests and responses.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public List<LogLine> flowLogs(
            @McpToolParam(description = "Returned by run-flow.") String executionId,
            @McpToolParam(description = "Only return entries of these kinds, e.g. [\"ERROR\", \"RESPONSE\"].",
                    required = false) List<LogEntryType> kinds) {
        return find(executionId).getLogger().snapshot().stream()
                .filter(entry -> kinds == null || kinds.isEmpty() || kinds.contains(entry.getKind()))
                .map(LogLine::of)
                .toList();
    }

    @McpTool(name = "send-request", description = "Send one HTTP request to the API behind a path, then use flow-status "
            + "and flow-logs to read the response.")
    public ExecutionStatus sendRequest(
            @McpToolParam(description = "GET, POST, PUT, PATCH or DELETE.") String method,
            @McpToolParam(description = "Path of the operation, with its query string.") String path,
            @McpToolParam(description = DIMENSIONS) Map<String, String> dimensions,
            @McpToolParam(description = "Whether to log in first.") boolean authenticated,
            @McpToolParam(description = "JSON body.", required = false) String body) {
        return ExecutionStatus.of(
                flowExecutorService.sendRequest(dimensions, method, path, authenticated, parse(body)));
    }

    @McpTool(name = "find-operations", description = "Search the operations of the API behind a path, from its "
            + "OpenAPI document. Use describe-operation for the parameters and schemas.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public List<OperationSummary> findOperations(
            @McpToolParam(description = DIMENSIONS) Map<String, String> dimensions,
            @McpToolParam(description = "Words the operation must all contain, e.g. create account.") String keyword) {
        return apiCatalog.search(pathResolver.resolve(dimensions), keyword).stream()
                .limit(MAX_OPERATIONS)
                .map(OperationSummary::of)
                .toList();
    }

    @McpTool(name = "describe-operation", description = "Parameters, body and response schemas of an operation.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public ApiOperation describeOperation(
            @McpToolParam(description = DIMENSIONS) Map<String, String> dimensions,
            @McpToolParam(description = "Returned by find-operations.") String id) {
        return apiCatalog.get(pathResolver.resolve(dimensions), id);
    }

    @McpTool(name = "refresh-operations", description = "Read the OpenAPI document of a path again. "
            + "Returns how many operations it has.")
    public int refreshOperations(@McpToolParam(description = DIMENSIONS) Map<String, String> dimensions) {
        return apiCatalog.refresh(pathResolver.resolve(dimensions));
    }

    @McpTool(name = "flow-traces", description = "What the services did for each traced request of an execution, by "
            + "trace id. Spans arrive a few seconds after the response.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public Map<String, List<TraceSpan>> flowTraces(
            @McpToolParam(description = "Returned by run-flow.") String executionId) {
        Map<String, List<TraceSpan>> traces = new LinkedHashMap<>();
        find(executionId).getLogger().snapshot().stream()
                .map(entry -> entry.getMetadata().get(TraceRequestCustomizer.TRACE_ID))
                .filter(Objects::nonNull)
                .map(Object::toString)
                .forEach(traceId -> traces.put(traceId, traceStore.find(traceId)));
        return traces;
    }

    @McpTool(name = "cancel-flow", description = "Stop an execution.")
    public ExecutionStatus cancelFlow(@McpToolParam(description = "Returned by run-flow.") String executionId) {
        FlowExecution execution = find(executionId);
        execution.cancel();
        return ExecutionStatus.of(execution);
    }

    @McpTool(name = "run-suite", description = "Start a suite of every flow on the paths open to suites. "
            + "Returns false when one is already running. Its report then appears in list-reports.")
    public boolean runSuite(
            @McpToolParam(description = "Whether the first failed flow ends the suite.", required = false)
            Boolean stopOnFailure,
            @McpToolParam(description = "Type of the flow to resume from, e.g. the one that failed.", required = false)
            String resumeFrom) {
        return reportService.start(Boolean.TRUE.equals(stopOnFailure), resumeFrom);
    }

    @McpTool(name = "suite-status", description = "Whether a suite is running, and how many flows it has completed.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public SuiteStatus suiteStatus() {
        return new SuiteStatus(reportService.isRunning(), reportService.completedFlows());
    }

    @McpTool(name = "cancel-suite", description = "Stop the running suite. Returns false when there is none.")
    public boolean cancelSuite() {
        return reportService.cancel();
    }

    @McpTool(name = "list-reports", description = "Results of the latest suites.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public ReportPage listReports() {
        return reportService.list(0, 10);
    }

    @McpTool(name = "list-scripts", description = "List the flows written as Groovy scripts, with their source.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public List<StoredScript> listScripts() {
        return scriptService.list();
    }

    @McpTool(name = "run-script", description = "Run a flow script without saving it, then use flow-status and "
            + "flow-logs. Refused unless scripts are editable.")
    public ExecutionStatus runScript(
            @McpToolParam(description = "Source of the script.") String script,
            @McpToolParam(description = DIMENSIONS) Map<String, String> dimensions,
            @McpToolParam(description = "Parameters of the flow, by name.", required = false)
            Map<String, String> parameters) {
        return ExecutionStatus.of(scriptService.run(dimensions, new ScriptDraft(script, null, parameters)));
    }

    @McpTool(name = "save-script", description = "Save a flow script. Refused unless scripts are editable.")
    public StoredScript saveScript(
            @McpToolParam(description = "Source of the script.") String script,
            @McpToolParam(description = "Revision of the script it replaces, as returned by list-scripts.",
                    required = false) String revision) {
        return scriptService.save(new ScriptDraft(script, revision, null));
    }

    @McpTool(name = "validate-script", description = "Check that a flow script can be loaded, without saving or "
            + "running it. Returns its errors, or nothing when it is valid. Refused unless scripts are editable.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public List<String> validateScript(@McpToolParam(description = "Source of the script.") String script) {
        try {
            scriptService.validate(new ScriptDraft(script, null, null));
            return List.of();
        } catch (InvalidScriptException e) {
            return e.getMessage().lines().toList();
        }
    }

    @McpTool(name = "delete-script", description = "Delete a saved flow script. Refused unless scripts are editable.")
    public void deleteScript(@McpToolParam(description = "Type of its flow, as returned by list-scripts.") String type) {
        scriptService.delete(type);
    }

    @McpTool(name = "get-statistics", description = "Runs, failures and durations of each flow, and responses by "
            + "status, since the figures were last reset.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public StatsService.Stats getStatistics() {
        return statsService.snapshot();
    }

    @McpTool(name = "list-sessions", description = "Logged-in sessions kept for later flows, without their secrets.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public List<SessionSummary> listSessions() {
        return sessionService.list();
    }

    @McpTool(name = "clear-sessions", description = "Forget every session, so that the next flows log in again.")
    public void clearSessions() {
        sessionService.clear();
    }

    private JsonNode parse(String body) {
        if (StringUtils.isBlank(body)) {
            return null;
        }
        return jsonMapper.readTree(body);
    }

    private FlowExecution find(String executionId) {
        return executionRegistry.find(executionId)
                .orElseThrow(() -> new NoSuchElementException("Unknown execution '%s'".formatted(executionId)));
    }

    public record SuiteStatus(boolean running, int completedFlows) {
    }

    public record OperationSummary(String id, String method, String path, String summary) {

        static OperationSummary of(ApiOperation operation) {
            return new OperationSummary(operation.id(), operation.method(), operation.path(), operation.summary());
        }
    }

    public record LogLine(LogEntryType kind, String text) {

        static LogLine of(LogEntry entry) {
            return new LogLine(entry.getKind(), entry.getData());
        }
    }
}
