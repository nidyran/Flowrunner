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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.flowrunner.execution.FlowExecution;
import dev.flowrunner.execution.FlowStatus;
import dev.flowrunner.logger.FlowExecutionLogger;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;
import reactor.core.Disposable;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Covers {@link ExecutionController}: executions are listed with their status, their log is read, one feed
 * follows them all, and unknown ones are
 * reported.
 */
@SpringBootTest(properties = "spring.config.location=classpath:/flow-test-execution.yaml")
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class ExecutionControllerTests {

    private final ExecutionController controller;
    private final FlowExecutorService flowExecutorService;

    @Test
    void executionIsListedAndItsLogRead() throws InterruptedException {
        FlowExecution execution =
                flowExecutorService.runFlow("authentication", Map.of("application", "customer"), null);
        assertThat(execution.await(Duration.ofSeconds(20))).isTrue();

        assertThat(controller.list())
                .filteredOn(status -> status.executionId().equals(execution.getId()))
                .singleElement()
                .satisfies(status -> {
                    assertThat(status.status()).isEqualTo(FlowStatus.SUCCEEDED);
                    assertThat(status.path()).isEqualTo("dev.customer.web");
                });
        assertThat(controller.log(execution.getId()))
                .extracting(FlowExecutionLogger.LogEntry::getData)
                .contains("Execution completed successfully.");
    }

    @Test
    void feedFollowsTheExecutionsThatStart() throws InterruptedException {
        List<FeedEntry> received = new CopyOnWriteArrayList<>();
        Disposable feed = controller.feed().subscribe(received::add);
        FlowExecution first =
                flowExecutorService.runFlow("authentication", Map.of("application", "customer"), null);
        FlowExecution second =
                flowExecutorService.runFlow("authentication", Map.of("application", "backoffice"), null);
        assertThat(first.await(Duration.ofSeconds(20))).isTrue();
        assertThat(second.await(Duration.ofSeconds(20))).isTrue();

        for (FlowExecution execution : List.of(first, second)) {
            assertThat(received)
                    .filteredOn(entry -> entry.executionId().equals(execution.getId()))
                    .hasSameSizeAs(controller.log(execution.getId()).stream()
                            .filter(entry -> entry.getKind() != FlowExecutionLogger.LogEntryType.END_SECTION)
                            .toList())
                    .allSatisfy(entry -> assertThat(entry.path()).isEqualTo(execution.getPath().path()))
                    .extracting(FeedEntry::text)
                    .contains("Execution completed successfully.");
        }
        feed.dispose();
    }

    @Test
    void unknownExecutionIsReported() {
        assertThatThrownBy(() -> controller.log("nope"))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessage("Unknown execution 'nope'");
    }
}
