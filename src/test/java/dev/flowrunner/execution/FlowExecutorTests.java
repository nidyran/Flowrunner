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
package dev.flowrunner.execution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.flowrunner.handlers.FlowNotFoundException;
import dev.flowrunner.handlers.FlowRunnerHandler;
import dev.flowrunner.handlers.FlowRunnerRegistry;
import dev.flowrunner.handlers.Precondition;
import dev.flowrunner.logger.FlowExecutionLogger;
import dev.flowrunner.logger.FlowExecutionLogger.LogEntry;
import dev.flowrunner.logger.FlowExecutionLogger.LogEntryType;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Covers {@link FlowExecutor}:
 * <ul>
 *   <li>successful flows, and flows failing with an exception, a failed assertion or a logged error</li>
 *   <li>cancellation while a flow is waiting, and the time limit</li>
 *   <li>flows refused because of their pattern, version or tags</li>
 *   <li>preconditions that are met, adjusted, ignored, failing or skipping the flow, with and without brave mode</li>
 *   <li>"run all", which leaves out manual and unsupported flows and goes on after a failure</li>
 *   <li>simultaneous flows, whose logs must not mix</li>
 * </ul>
 */
@SpringBootTest(properties = "spring.config.location=classpath:/flow-test-execution.yaml")
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class FlowExecutorTests {

    private static final Duration LONG_ENOUGH = Duration.ofSeconds(20);

    private final FlowExecutor flowExecutor;
    private final FlowRunnerRegistry flowRegistry;
    private final FlowExecutionRegistry executionRegistry;
    private final DimensionPathResolver pathResolver;

    @Test
    void successfulFlowReceivesItsParametersAndPath() throws InterruptedException {
        FlowExecution execution = run(new TestFlow(parameters -> FlowExecutionLogger.info(
                "Hello %s on %s".formatted(parameters.get("name"), ExecutionContext.current().getPath()))));

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
        assertThat(messages(execution, LogEntryType.INFO)).contains("Hello Bob on dev.customer.web");
        assertThat(messages(execution, LogEntryType.SUCCESS)).containsExactly("Execution completed successfully.");
        assertThat(executionRegistry.find(execution.getId())).contains(execution);
    }

    @Test
    void exceptionFailsTheFlow() throws InterruptedException {
        FlowExecution execution = run(new TestFlow(parameters -> {
            throw new IllegalStateException("broken");
        }));

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.FAILED);
        assertThat(messages(execution, LogEntryType.ERROR))
                .containsExactly("IllegalStateException: broken", "Execution completed with errors.");
    }

    @Test
    void failedAssertionFailsTheFlow() throws InterruptedException {
        FlowExecution execution = run(new TestFlow(parameters -> assertThat(1).isEqualTo(2)));

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.FAILED);
    }

    @Test
    void loggedErrorFailsTheFlow() throws InterruptedException {
        FlowExecution execution = run(new TestFlow(parameters -> FlowExecutionLogger.error("wrong balance")));

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.FAILED);
    }

    @Test
    void cancellationStopsAWaitingFlow() throws InterruptedException {
        CountDownLatch waiting = new CountDownLatch(1);
        AtomicBoolean continued = new AtomicBoolean();
        FlowExecution execution = start(new TestFlow(parameters -> {
            waiting.countDown();
            sleep(Duration.ofSeconds(60));
            FlowExecutionLogger.info("still running");
            continued.set(true);
        }));

        assertThat(waiting.await(10, TimeUnit.SECONDS)).isTrue();
        execution.cancel();

        assertThat(execution.await(LONG_ENOUGH)).isTrue();
        assertThat(continued).isFalse();
        assertThat(execution.getStatus()).isEqualTo(FlowStatus.CANCELLED);
        assertThat(messages(execution, LogEntryType.ERROR))
                .containsExactly("Execution cancelled by the user", "Execution cancelled.");
    }

    @Test
    void unsubscribingFromTheLogCancelsTheFlow() throws InterruptedException {
        FlowExecution execution = start(new TestFlow(parameters -> sleep(Duration.ofSeconds(60))));

        execution.stream().blockFirst(Duration.ofSeconds(10));

        assertThat(execution.await(LONG_ENOUGH)).isTrue();
        assertThat(execution.getStatus()).isEqualTo(FlowStatus.CANCELLED);
    }

    @Test
    void timeLimitStopsTheFlow() throws InterruptedException {
        FlowExecution execution = run(new TestFlow(parameters -> sleep(Duration.ofSeconds(60))));

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.FAILED);
        assertThat(messages(execution, LogEntryType.ERROR))
                .contains("Flow stopped after exceeding the time limit of 1500 ms");
    }

    @Test
    void unknownFlowIsRejected() {
        assertThatThrownBy(() -> flowExecutor.start("missing", customer(), Map.of()))
                .isInstanceOf(FlowNotFoundException.class)
                .hasMessage("Unknown flow 'missing'");
    }

    @Test
    void unsupportedPathVersionAndTagsAreAllReported() throws InterruptedException {
        FlowExecution execution = run(new TestFlow(parameters -> FlowExecutionLogger.info("ran")) {
            @Override
            public String supportedDimensionsPattern() {
                return "prod";
            }

            @Override
            public int sinceVersion() {
                return 6;
            }

            @Override
            public Set<String> tags() {
                return Set.of("retail", "corporate");
            }
        });

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.FAILED);
        assertThat(messages(execution, LogEntryType.INFO)).doesNotContain("ran");
        assertThat(messages(execution, LogEntryType.ERROR).getFirst())
                .contains("Flow 'test-flow' doesn't support 'dev.customer.web'")
                .contains("requires version 6 or later, but 'dev.customer.web' is version 5")
                .contains("requires the tags [corporate], missing on 'dev.customer.web'");
    }

    @Test
    void flowIsRefusedFromTheVersionItEndsAt() throws InterruptedException {
        FlowExecution execution = run(new TestFlow(parameters -> {
        }) {
            @Override
            public int untilVersion() {
                return 5;
            }
        });

        assertThat(messages(execution, LogEntryType.ERROR).getFirst()).contains("is only supported before version 5");
    }

    @Test
    void unmetPreconditionIsAdjustedThenTheFlowRunsInItsOwnSession() throws InterruptedException {
        AtomicBoolean ready = new AtomicBoolean();
        AtomicReference<Boolean> leaked = new AtomicReference<>();
        FlowExecution execution = run(flowWith(new TestPrecondition(ready, false, true), () -> leaked.set(
                ExecutionContext.current().getState().getAttribute("adjusted", Boolean.class).isPresent())));

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
        assertThat(ready).isTrue();
        assertThat(leaked.get()).isFalse();
    }

    @Test
    void preconditionNeedingBraveModeSkipsTheFlowElsewhere() throws InterruptedException {
        AtomicBoolean ready = new AtomicBoolean();
        AtomicBoolean ran = new AtomicBoolean();
        FlowRunnerHandler flow = flowWith(new TestPrecondition(ready, true, true), () -> ran.set(true));

        FlowExecution execution = run(flow);

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.SKIPPED);
        assertThat(ready).isFalse();
        assertThat(ran).isFalse();

        FlowExecution brave = flowExecutor.start(
                flow, pathResolver.resolve(Map.of("application", "backoffice")), Map.of());
        assertThat(brave.await(LONG_ENOUGH)).isTrue();
        assertThat(brave.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
        assertThat(ran).isTrue();
    }

    @Test
    void failingPreconditionOnlyWarnsByDefault() throws InterruptedException {
        Precondition failing = parameters -> {
            throw new IllegalStateException("unreachable");
        };
        FlowExecution execution = run(flowWith(failing, () -> FlowExecutionLogger.info("ran")));

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
        assertThat(messages(execution, LogEntryType.WARNING).getFirst()).contains("failed (unreachable), running");
        assertThat(messages(execution, LogEntryType.INFO)).contains("ran");
    }

    @Test
    void runAllLeavesOutManualAndUnsupportedFlowsAndGoesOnAfterAFailure() throws InterruptedException {
        List<FlowRunnerHandler> flows = List.of(
                named("a-fails", ".*", false, "a", true),
                named("b-succeeds", ".*", false, "b", false),
                named("c-manual", ".*", true, "c", false),
                named("d-elsewhere", "prod", false, "d", false));
        flows.forEach(flowRegistry::register);
        try {
            FlowExecution execution = flowExecutor.startAll(customer());
            assertThat(execution.await(LONG_ENOUGH)).isTrue();

            assertThat(execution.getStatus()).isEqualTo(FlowStatus.FAILED);
            assertThat(messages(execution, LogEntryType.INFO)).contains("a", "b").doesNotContain("c", "d");
        } finally {
            flows.forEach(flow -> flowRegistry.unregister(flow.type()));
        }
    }

    @Test
    void simultaneousFlowsKeepTheirLogsApart() throws InterruptedException {
        CountDownLatch bothRunning = new CountDownLatch(2);
        Consumer<Map<String, String>> body = parameters -> {
            bothRunning.countDown();
            await(bothRunning);
            FlowExecutionLogger.info("I am " + parameters.get("name"));
        };
        FlowExecution first = flowExecutor.start(new TestFlow(body), customer(), Map.of("name", "first"));
        FlowExecution second = flowExecutor.start(new TestFlow(body), customer(), Map.of("name", "second"));

        assertThat(first.await(LONG_ENOUGH)).isTrue();
        assertThat(second.await(LONG_ENOUGH)).isTrue();
        assertThat(messages(first, LogEntryType.INFO)).contains("I am first").doesNotContain("I am second");
        assertThat(messages(second, LogEntryType.INFO)).contains("I am second").doesNotContain("I am first");
    }

    @Test
    void javaFlowsCannotBeReplacedAtRuntime() {
        FlowRunnerHandler impostor = named("authentication", ".*", false, "", false);

        assertThatThrownBy(() -> flowRegistry.register(impostor))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Flow type 'authentication' belongs to a Java flow");
    }

    private DimensionPath customer() {
        return pathResolver.resolve(Map.of("application", "customer"));
    }

    private FlowExecution start(FlowRunnerHandler flow) {
        return flowExecutor.start(flow, customer(), Map.of("name", "Bob"));
    }

    private FlowExecution run(FlowRunnerHandler flow) throws InterruptedException {
        FlowExecution execution = start(flow);
        assertThat(execution.await(LONG_ENOUGH)).isTrue();
        return execution;
    }

    private static List<String> messages(FlowExecution execution, LogEntryType kind) {
        return execution.getLogger().snapshot().stream()
                .filter(entry -> kind == entry.getKind())
                .map(LogEntry::getData)
                .toList();
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(1, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static FlowRunnerHandler flowWith(Precondition precondition, Runnable body) {
        return new TestFlow(parameters -> body.run()) {
            @Override
            public List<Precondition> preconditions() {
                return List.of(precondition);
            }
        };
    }

    private static FlowRunnerHandler named(String type, String pattern, boolean manual, String message, boolean fails) {
        return new TestFlow(parameters -> {
            FlowExecutionLogger.info(message);
            if (fails) {
                throw new IllegalStateException("failed on purpose");
            }
        }) {
            @Override
            public String type() {
                return type;
            }

            @Override
            public String supportedDimensionsPattern() {
                return pattern;
            }

            @Override
            public boolean manual() {
                return manual;
            }
        };
    }

    @RequiredArgsConstructor
    static class TestFlow implements FlowRunnerHandler {

        private final Consumer<Map<String, String>> body;

        @Override
        public void run(Map<String, String> parameters) {
            body.accept(parameters);
        }

        @Override
        public String friendlyName() {
            return "Test Flow";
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

    @RequiredArgsConstructor
    static class TestPrecondition implements Precondition {

        private final AtomicBoolean ready;
        private final boolean requiresBraveMode;
        private final boolean skipsFlowWhenNotMet;

        @Override
        public boolean isMet(Map<String, String> parameters) {
            return ready.get();
        }

        @Override
        public void adjust(Map<String, String> parameters) {
            ExecutionContext.current().getState().setAttribute("adjusted", true);
            ready.set(true);
        }

        @Override
        public boolean requiresBraveMode() {
            return requiresBraveMode;
        }

        @Override
        public boolean skipsFlowWhenNotMet() {
            return skipsFlowWhenNotMet;
        }
    }
}
