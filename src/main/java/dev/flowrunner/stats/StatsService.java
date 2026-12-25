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

import dev.flowrunner.execution.FlowCompletedEvent;
import dev.flowrunner.execution.FlowStatus;
import dev.flowrunner.http.ResponseReceivedEvent;
import dev.flowrunner.storage.JsonFileStore;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Counts flows and requests. The figures are saved when the application stops, and continue at the next start.
 */
@Service
@RequiredArgsConstructor
public class StatsService {

    private static final String FILE = "stats.json";

    private final JsonFileStore fileStore;
    private Instant since = Instant.now();
    private final Map<FlowStatus, Long> flowsByStatus = new EnumMap<>(FlowStatus.class);
    private final Map<Integer, Long> responsesByStatus = new TreeMap<>();
    private final Map<String, FlowStats> flows = new TreeMap<>();

    @PostConstruct
    synchronized void load() {
        fileStore.read(FILE, Stats.class).ifPresent(saved -> {
            since = saved.since();
            flowsByStatus.putAll(saved.flowsByStatus());
            responsesByStatus.putAll(saved.responsesByStatus());
            flows.putAll(saved.flows());
        });
    }

    @PreDestroy
    synchronized void save() {
        fileStore.write(FILE, snapshot());
    }

    @EventListener
    public synchronized void onFlowCompleted(FlowCompletedEvent event) {
        flowsByStatus.merge(event.status(), 1L, Long::sum);
        if (event.status() != FlowStatus.SKIPPED) {
            flows.merge(event.friendlyName(), FlowStats.of(event), FlowStats::plus);
        }
    }

    @EventListener
    public synchronized void onResponseReceived(ResponseReceivedEvent event) {
        responsesByStatus.merge(event.status(), 1L, Long::sum);
    }

    public synchronized Stats snapshot() {
        return new Stats(since, new TreeMap<>(flowsByStatus), new TreeMap<>(responsesByStatus), new TreeMap<>(flows));
    }

    public synchronized void reset() {
        since = Instant.now();
        flowsByStatus.clear();
        responsesByStatus.clear();
        flows.clear();
    }

    public record Stats(
            Instant since,
            Map<FlowStatus, Long> flowsByStatus,
            Map<Integer, Long> responsesByStatus,
            Map<String, FlowStats> flows) {
    }

    public record FlowStats(long runs, long failures, long totalMillis, long slowestMillis) {

        static FlowStats of(FlowCompletedEvent event) {
            long failures = 0;
            if (event.status() != FlowStatus.SUCCEEDED) {
                failures = 1;
            }
            long millis = event.duration().toMillis();
            return new FlowStats(1, failures, millis, millis);
        }

        FlowStats plus(FlowStats other) {
            return new FlowStats(
                    runs + other.runs,
                    failures + other.failures,
                    totalMillis + other.totalMillis,
                    Math.max(slowestMillis, other.slowestMillis));
        }
    }
}
