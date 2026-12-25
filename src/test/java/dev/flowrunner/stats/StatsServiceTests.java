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
package dev.flowrunner.stats;

import static org.assertj.core.api.Assertions.assertThat;

import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.DimensionPathResolver;
import dev.flowrunner.execution.FlowCompletedEvent;
import dev.flowrunner.execution.FlowStatus;
import dev.flowrunner.http.ResponseReceivedEvent;
import dev.flowrunner.storage.JsonFileStore;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.time.Duration;
import java.util.Map;

/**
 * Covers {@link StatsService}: flows and responses are counted, skipped flows have no duration, and the figures survive
 * a restart until they are reset.
 */
@SpringBootTest(properties = {
        "spring.config.location=classpath:/flow-test-execution.yaml",
        "flowrunner.storage.directory=target/flowrunner-storage/stats"
})
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class StatsServiceTests {

    private final StatsService statsService;
    private final JsonFileStore fileStore;
    private final ApplicationEventPublisher eventPublisher;
    private final DimensionPathResolver pathResolver;

    @BeforeEach
    void reset() {
        statsService.reset();
    }

    @Test
    void countsFlowsAndResponses() {
        complete(FlowStatus.SUCCEEDED, 100);
        complete(FlowStatus.FAILED, 300);
        complete(FlowStatus.SKIPPED, 1);
        eventPublisher.publishEvent(new ResponseReceivedEvent(path(), "GET", 404, 12));

        StatsService.Stats stats = statsService.snapshot();
        assertThat(stats.flowsByStatus()).containsOnly(
                Map.entry(FlowStatus.SUCCEEDED, 1L), Map.entry(FlowStatus.FAILED, 1L), Map.entry(FlowStatus.SKIPPED, 1L));
        assertThat(stats.responsesByStatus()).containsOnly(Map.entry(404, 1L));
        assertThat(stats.flows()).containsOnly(Map.entry("Orders", new StatsService.FlowStats(2, 1, 400, 300)));
    }

    @Test
    void figuresSurviveARestart() {
        complete(FlowStatus.SUCCEEDED, 100);
        StatsService.Stats before = statsService.snapshot();
        statsService.save();

        StatsService restarted = new StatsService(fileStore);
        restarted.load();

        assertThat(restarted.snapshot()).isEqualTo(before);
    }

    private void complete(FlowStatus status, long millis) {
        eventPublisher.publishEvent(
                new FlowCompletedEvent("orders", "Orders", path(), status, Duration.ofMillis(millis)));
    }

    private DimensionPath path() {
        return pathResolver.resolve(Map.of("application", "customer"));
    }
}
