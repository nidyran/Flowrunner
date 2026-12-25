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
package com.example.consumer;

import static org.assertj.core.api.Assertions.assertThat;

import dev.flowrunner.FlowrunnerApplication;
import dev.flowrunner.execution.DimensionPathResolver;
import dev.flowrunner.execution.FlowExecution;
import dev.flowrunner.execution.FlowExecutor;
import dev.flowrunner.execution.FlowStatus;
import dev.flowrunner.handlers.FlowRunnerHandler;
import dev.flowrunner.handlers.FlowRunnerRegistry;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.server.AbstractConfigurableWebServerFactory;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.time.Duration;
import java.util.Map;

/**
 * Covers the use of Flowrunner as a library: an application of another package runs its own flow, and only its own
 * machine can connect by default.
 */
@SpringBootTest(
        classes = LibraryTests.ConsumerApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.config.location=classpath:/flow-test-execution.yaml")
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class LibraryTests {

    private final FlowRunnerRegistry flowRegistry;
    private final FlowExecutor flowExecutor;
    private final DimensionPathResolver pathResolver;
    private final AbstractConfigurableWebServerFactory webServerFactory;
    private final ObjectProvider<FlowrunnerApplication> flowrunnerApplication;

    @Test
    void flowOfTheApplicationRuns() throws InterruptedException {
        FlowExecution execution = flowExecutor.start(
                flowRegistry.get("private"), pathResolver.resolve(Map.of("application", "customer")), Map.of());

        assertThat(execution.await(Duration.ofSeconds(20))).isTrue();
        assertThat(execution.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
        assertThat(flowrunnerApplication.stream()).isEmpty();
    }

    @Test
    void onlyThisMachineCanConnectByDefault() {
        assertThat(webServerFactory.getAddress().isLoopbackAddress()).isTrue();
    }

    /**
     * Imports its flow because classes nested in a test are left out of component scans.
     */
    @SpringBootApplication
    @Import(PrivateFlow.class)
    static class ConsumerApplication {
    }

    static class PrivateFlow implements FlowRunnerHandler {

        @Override
        public String type() {
            return "private";
        }

        @Override
        public String module() {
            return "consumer";
        }

        @Override
        public String supportedDimensionsPattern() {
            return ".*";
        }

        @Override
        public void run(Map<String, String> parameters) {
        }
    }
}
