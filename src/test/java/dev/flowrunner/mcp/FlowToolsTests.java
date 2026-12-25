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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.flowrunner.execution.FlowExecutionRegistry;
import dev.flowrunner.execution.FlowStatus;
import dev.flowrunner.logger.FlowExecutionLogger.LogEntryType;
import dev.flowrunner.script.ScriptAccessException;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Covers {@link FlowTools}: flows are listed, run and read by execution, unknown executions are reported, scripts stay
 * read-only by default, and the server really announces its tools over HTTP.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.config.location=classpath:/flow-test-execution.yaml",
                "spring.ai.mcp.server.enabled=true",
                "spring.ai.mcp.server.protocol=STREAMABLE"
        })
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class FlowToolsTests {

    private static final Map<String, String> CUSTOMER = Map.of("application", "customer");

    private final FlowTools flowTools;
    private final FlowExecutionRegistry executionRegistry;

    @LocalServerPort
    private int port;

    @Test
    void flowIsListedRunAndRead() throws InterruptedException {
        assertThat(flowTools.listPaths()).contains(Map.of("environment", "dev", "application", "backoffice"));
        assertThat(flowTools.listFlows(CUSTOMER)).extracting(FlowSummary::type).contains("authentication");

        String id = flowTools.runFlow("authentication", CUSTOMER, null).executionId();
        assertThat(executionRegistry.find(id).orElseThrow().await(Duration.ofSeconds(20))).isTrue();

        assertThat(flowTools.flowStatus(id).status()).isEqualTo(FlowStatus.SUCCEEDED);
        assertThat(flowTools.flowLogs(id, List.of(LogEntryType.SUCCESS)))
                .extracting(FlowTools.LogLine::text)
                .contains("Execution completed successfully.");
    }

    @Test
    void unknownExecutionIsReported() {
        assertThatThrownBy(() -> flowTools.flowStatus("nope"))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessage("Unknown execution 'nope'");
    }

    @Test
    void scriptsAreReadOnlyByDefault() {
        assertThatThrownBy(() -> flowTools.runScript("flow(type: 'a') { }", CUSTOMER, null))
                .isInstanceOf(ScriptAccessException.class);
    }

    @Test
    void serverAnswersOverHttp() throws IOException, InterruptedException {
        HttpRequest initialize = HttpRequest.newBuilder(URI.create("http://localhost:%d/mcp".formatted(port)))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .timeout(Duration.ofSeconds(20))
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {
                          "protocolVersion": "2025-06-18", "capabilities": {},
                          "clientInfo": {"name": "test", "version": "1"}}}
                        """))
                .build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> response = client.send(initialize, HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).contains("\"tools\"");
        }
    }
}
