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
package dev.flowrunner.suite;

import static org.assertj.core.api.Assertions.assertThat;

import dev.flowrunner.execution.FlowStatus;
import dev.flowrunner.handlers.FlowRunnerHandler;
import dev.flowrunner.handlers.Precondition;
import dev.flowrunner.logger.FlowExecutionLogger;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Covers {@link SuiteRunner}: only paths open to suites and non-manual flows are planned, the figures of a suite with
 * passed, failed and skipped flows, stopping at the first failure, resuming from a flow, and interruption.
 */
@SpringBootTest(properties = {
        "spring.config.location=classpath:/flow-test-execution.yaml",
        "flowrunner.samples.enabled=false"
})
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class SuiteRunnerTests {

    private final SuiteRunner suiteRunner;

    @Test
    void plansNonManualFlowsOnThePathsOpenToSuites() {
        assertThat(suiteRunner.plan())
                .allSatisfy(planned -> assertThat(planned.path().path()).isEqualTo("dev.backoffice"))
                .extracting(planned -> planned.handler().type())
                .contains("passing", "failing", "skipped")
                .doesNotContain("manual");
    }

    @Test
    void summarizesTheOutcomeOfEveryFlow() {
        List<String> completed = new ArrayList<>();
        SuiteResult result = suiteRunner.run(new SuiteOptions(false, "passing", flow -> completed.add(flow.type())));

        assertThat(result.flows()).extracting(FlowReport::type).containsExactly("passing", "failing", "skipped");
        assertThat(completed).containsExactly("passing", "failing", "skipped");
        assertThat(result.flows()).extracting(FlowReport::status)
                .containsExactly(FlowStatus.SUCCEEDED, FlowStatus.FAILED, FlowStatus.SKIPPED);
        assertThat(result.flows().get(1).errorMessage()).isEqualTo("IllegalStateException: no stock");
        SuiteSummary summary = result.summary();
        assertThat(summary.total()).isEqualTo(3);
        assertThat(summary.passed()).isEqualTo(1);
        assertThat(summary.failed()).isEqualTo(1);
        assertThat(summary.skipped()).isEqualTo(1);
        assertThat(summary.successRate()).isEqualTo(50);
    }

    @Test
    void stopsAtTheFirstFailure() {
        SuiteResult result = suiteRunner.run(new SuiteOptions(true, "passing", flow -> {
        }));

        assertThat(result.flows()).extracting(FlowReport::type).containsExactly("passing", "failing");
    }

    @Test
    void interruptionReturnsWhatRanSoFar() {
        Thread caller = Thread.currentThread();
        SuiteResult result = suiteRunner.run(new SuiteOptions(false, "passing", flow -> {
            caller.interrupt();
            waitForInterruption();
        }));

        assertThat(Thread.interrupted()).isTrue();
        assertThat(result.flows()).extracting(FlowReport::type).containsExactly("passing");
    }

    /**
     * Holds the suite until its interruption reached the thread running the flows.
     */
    private static void waitForInterruption() {
        try {
            Thread.sleep(Duration.ofSeconds(10));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @TestConfiguration
    static class Flows {

        @Bean
        @Order(1)
        FlowRunnerHandler passing() {
            return new SuiteFlow("passing", false, List.of(), () -> {
            });
        }

        @Bean
        @Order(2)
        FlowRunnerHandler failing() {
            return new SuiteFlow("failing", false, List.of(), () -> {
                throw new IllegalStateException("no stock");
            });
        }

        @Bean
        @Order(3)
        FlowRunnerHandler skipped() {
            return new SuiteFlow("skipped", false, List.of(new Unmet()), () -> {
            });
        }

        @Bean
        @Order(4)
        FlowRunnerHandler manual() {
            return new SuiteFlow("manual", true, List.of(), () -> {
            });
        }
    }

    static class Unmet implements Precondition {

        @Override
        public boolean isMet(Map<String, String> parameters) {
            return false;
        }

        @Override
        public boolean skipsFlowWhenNotMet() {
            return true;
        }
    }

    record SuiteFlow(String type, boolean manual, List<Precondition> preconditions, Runnable body)
            implements FlowRunnerHandler {

        @Override
        public void run(Map<String, String> parameters) {
            FlowExecutionLogger.info("running " + type);
            body.run();
        }

        @Override
        public String supportedDimensionsPattern() {
            return ".*";
        }

        @Override
        public String module() {
            return "test";
        }
    }
}
