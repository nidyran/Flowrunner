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

import static org.assertj.core.api.Assertions.assertThat;

import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.DimensionPathResolver;
import dev.flowrunner.execution.FlowExecution;
import dev.flowrunner.execution.FlowExecutor;
import dev.flowrunner.execution.FlowStatus;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.time.Duration;
import java.util.Map;

/**
 * Covers the sample flows shipped with the application: the login succeeds when no authenticator is registered, and
 * the HTTP check passes or fails depending on the status of the called path.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.config.location=classpath:/flow-test-execution.yaml")
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class SampleHandlersTests {

    private final FlowExecutor flowExecutor;
    private final DimensionPathResolver pathResolver;

    @LocalServerPort
    private int port;

    private DimensionPath path;

    @BeforeEach
    void targetThisApplication() {
        path = pathResolver.resolve(Map.of("environment", "dev", "application", "customer"));
        path.instances().getFirst().getMetadata().put("base-uri", "http://localhost:" + port);
    }

    @Test
    void authenticationSucceedsWithoutAuthenticator() throws InterruptedException {
        assertThat(run("authentication", Map.of())).isEqualTo(FlowStatus.SUCCEEDED);
    }

    @Test
    void httpCheckPassesOnTheExpectedStatus() throws InterruptedException {
        assertThat(run("http-check", Map.of("path", "/api/flowrunner/config"))).isEqualTo(FlowStatus.SUCCEEDED);
    }

    @Test
    void httpCheckFailsOnAnotherStatus() throws InterruptedException {
        assertThat(run("http-check", Map.of("path", "/missing"))).isEqualTo(FlowStatus.FAILED);
    }

    private FlowStatus run(String type, Map<String, String> parameters) throws InterruptedException {
        FlowExecution execution = flowExecutor.start(type, path, parameters);
        assertThat(execution.await(Duration.ofSeconds(20))).isTrue();
        return execution.getStatus();
    }
}
