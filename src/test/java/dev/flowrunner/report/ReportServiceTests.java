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
package dev.flowrunner.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.flowrunner.api.ReportController;
import dev.flowrunner.handlers.FlowRunnerHandler;
import dev.flowrunner.logger.FlowExecutionLogger;
import dev.flowrunner.suite.SuiteOptions;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Covers the reports of suites:
 * <ul>
 *   <li>content of the page, which escapes what flows log, and of the JUnit file</li>
 *   <li>paging, unknown names and deletion of the oldest reports</li>
 *   <li>background runs: only one at a time, and nothing stored once cancelled</li>
 *   <li>schedules, which are saved, reported and checked</li>
 * </ul>
 */
@SpringBootTest(properties = {
        "spring.config.location=classpath:/flow-test-execution.yaml",
        "flowrunner.samples.enabled=false",
        "flowrunner.reports.max-reports=2",
        "flowrunner.storage.directory=target/flowrunner-storage/report-service"
})
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class ReportServiceTests {

    private static CountDownLatch slowFlowStarted = new CountDownLatch(1);
    private static boolean slow;

    private final ReportService reportService;
    private final ReportScheduler reportScheduler;
    private final ReportController reportController;

    @Test
    void pageAndJUnitFileDescribeEveryFlow() throws IOException {
        String name = reportService.generate(SuiteOptions.all()).name();

        assertThat(Files.readString(reportService.find(name, ".html")))
                .contains("Escaping", "Failing", "dev.backoffice", "50%")
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;")
                .doesNotContain("<script>");
        assertThat(Files.readString(reportService.find(name, ".xml")))
                .contains("tests=\"2\"", "failures=\"1\"", "skipped=\"0\"")
                .contains("<testcase classname=\"dev.backoffice\" name=\"Escaping\"")
                .contains("<failure message=\"IllegalStateException: a &lt; b\">");
    }

    @Test
    void oldestReportsAreDeleted() {
        String first = reportService.generate(SuiteOptions.all()).name();
        String second = reportService.generate(SuiteOptions.all()).name();
        String third = reportService.generate(SuiteOptions.all()).name();

        assertThat(reportService.list(0, 20).items()).extracting(StoredReport::name).containsExactly(third, second);
        assertThat(reportService.list(0, 1).hasMore()).isTrue();
        assertThat(reportService.list(1, 1).items()).extracting(StoredReport::name).containsExactly(second);
        assertThat(reportService.latest(".html").getFileName()).hasToString(third + ".html");
        assertThatThrownBy(() -> reportService.find(first, ".html"))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessage("Unknown report '%s'".formatted(first));
    }

    @Test
    void namesAreNeverUsedAsPaths() {
        assertThatThrownBy(() -> reportService.find("../report-schedule", ".json"))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void onlyOneReportRunsAtATimeAndCancellingStoresNothing() throws InterruptedException {
        slowFlowStarted = new CountDownLatch(1);
        slow = true;
        try {
            int before = reportService.list(0, 20).totalItems();
            assertThat(reportController.run(false, null).getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
            assertThat(slowFlowStarted.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(reportController.status().running()).isTrue();
            assertThat(reportController.run(false, null).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

            assertThat(reportController.cancel().getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
            reportService.await();

            assertThat(reportController.cancel().getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(reportService.list(0, 20).totalItems()).isEqualTo(before);
        } finally {
            slow = false;
        }
    }

    @Test
    void suiteResumesFromAFlowOfTheSuite() throws InterruptedException {
        assertThat(reportController.run(true, "failing").getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        reportService.await();

        assertThat(reportController.status().completedFlows()).isEqualTo(1);
        assertThatThrownBy(() -> reportController.run(false, "nope"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Flow 'nope' is not part of the suite");
    }

    @Test
    void scheduleIsSavedAndReported() {
        assertThat(reportController.schedule(new ReportScheduler.Schedule(true, 3600)).nextRunAt()).isNotNull();
        assertThat(reportScheduler.schedule()).isEqualTo(new ReportScheduler.Schedule(true, 3600));

        ReportStatus disabled = reportController.schedule(new ReportScheduler.Schedule(false, 3600));
        assertThat(disabled.scheduled()).isFalse();
        assertThat(disabled.nextRunAt()).isNull();
    }

    @Test
    void unreasonableIntervalsAreRejected() {
        assertThatThrownBy(() -> reportScheduler.update(new ReportScheduler.Schedule(true, 5)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The interval must be between 1 minute and 7 days");
    }

    @TestConfiguration
    static class Flows {

        @Bean
        @Order(1)
        FlowRunnerHandler escaping() {
            return new ReportedFlow("escaping", () -> {
                FlowExecutionLogger.info("<script>alert(1)</script>");
                waitWhenSlow();
            });
        }

        @Bean
        @Order(2)
        FlowRunnerHandler failing() {
            return new ReportedFlow("failing", () -> {
                throw new IllegalStateException("a < b");
            });
        }

        private static void waitWhenSlow() {
            if (slow) {
                slowFlowStarted.countDown();
                try {
                    Thread.sleep(Duration.ofSeconds(1));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    record ReportedFlow(String type, Runnable body) implements FlowRunnerHandler {

        @Override
        public void run(Map<String, String> parameters) {
            body.run();
        }

        @Override
        public String friendlyName() {
            return type.substring(0, 1).toUpperCase() + type.substring(1);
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
