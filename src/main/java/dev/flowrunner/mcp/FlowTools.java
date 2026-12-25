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

import dev.flowrunner.api.FlowExecutorService;
import dev.flowrunner.api.ScriptDraft;
import dev.flowrunner.api.ScriptService;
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
import dev.flowrunner.script.StoredScript;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * What AI agents can do over the Model Context Protocol, when its server is enabled.
 */
@Component
@RequiredArgsConstructor
public class FlowTools {

    private static final String DIMENSIONS =
            "Value of each dimension by its key, e.g. {\"environment\": \"dev\", \"application\": \"customer\"}. "
                    + "Dimensions left out take their default value.";

    private final FlowRunnerRegistry flowRegistry;
    private final DimensionPathResolver pathResolver;
    private final FlowExecutorService flowExecutorService;
    private final FlowExecutionRegistry executionRegistry;
    private final ReportService reportService;
    private final ScriptService scriptService;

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

    @McpTool(name = "cancel-flow", description = "Stop an execution.")
    public ExecutionStatus cancelFlow(@McpToolParam(description = "Returned by run-flow.") String executionId) {
        FlowExecution execution = find(executionId);
        execution.cancel();
        return ExecutionStatus.of(execution);
    }

    @McpTool(name = "run-suite", description = "Start a suite of every flow on the paths open to suites. "
            + "Returns false when one is already running. Its report then appears in list-reports.")
    public boolean runSuite() {
        return reportService.start();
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

    private FlowExecution find(String executionId) {
        return executionRegistry.find(executionId)
                .orElseThrow(() -> new NoSuchElementException("Unknown execution '%s'".formatted(executionId)));
    }

    public record LogLine(LogEntryType kind, String text) {

        static LogLine of(LogEntry entry) {
            return new LogLine(entry.getKind(), entry.getData());
        }
    }
}
