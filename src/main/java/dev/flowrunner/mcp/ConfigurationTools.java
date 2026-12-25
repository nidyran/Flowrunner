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

import dev.flowrunner.api.ConfigurationService;
import dev.flowrunner.api.FlowrunnerApiService;
import dev.flowrunner.properties.FlowDimensionInstance;
import dev.flowrunner.properties.FlowProperties;
import dev.flowrunner.report.ReportScheduler;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/**
 * Lets AI agents change what flows run against, and when suites run.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnBooleanProperty(name = "flowrunner.headless.enabled", havingValue = false, matchIfMissing = true)
public class ConfigurationTools {

    private static final TypeReference<List<FlowDimensionInstance>> INSTANCES = new TypeReference<>() {
    };

    private final FlowrunnerApiService flowrunnerApiService;
    private final ConfigurationService configurationService;
    private final ReportScheduler reportScheduler;
    private final JsonMapper jsonMapper;

    @McpTool(name = "get-configuration", description = "The dimensions and their configured instances, with secrets "
            + "shown as ***.", annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public FlowProperties getConfiguration() {
        return flowrunnerApiService.getConfiguration();
    }

    @McpTool(name = "save-configuration", description = "Replace all the configured instances. Start from "
            + "get-configuration and send the whole list back: instances left out are removed, and values left as *** "
            + "are kept. Refused when it is invalid.")
    public FlowProperties saveConfiguration(
            @McpToolParam(description = "JSON array of instances, as in the 'configuration' of get-configuration.")
            String instances) {
        configurationService.save(jsonMapper.readValue(instances, INSTANCES));
        return getConfiguration();
    }

    @McpTool(name = "get-schedule", description = "Whether suites run on a schedule, and how often.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public ReportScheduler.Schedule getSchedule() {
        return reportScheduler.schedule();
    }

    @McpTool(name = "set-schedule", description = "Run suites on a schedule, or stop doing so. It survives restarts.")
    public ReportScheduler.Schedule setSchedule(
            @McpToolParam(description = "Whether suites run on a schedule.") boolean enabled,
            @McpToolParam(description = "Seconds between two suites, from 60 to 604800.") long intervalSeconds) {
        reportScheduler.update(new ReportScheduler.Schedule(enabled, intervalSeconds));
        return getSchedule();
    }
}
