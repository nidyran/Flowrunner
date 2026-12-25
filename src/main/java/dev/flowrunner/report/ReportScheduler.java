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

import dev.flowrunner.properties.ReportProperties;
import dev.flowrunner.storage.JsonFileStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Generates reports at a fixed interval. The schedule saved from the UI survives restarts and wins over the properties.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnBooleanProperty(name = "flowrunner.headless.enabled", havingValue = false, matchIfMissing = true)
public class ReportScheduler implements DisposableBean {

    static final Duration MIN_INTERVAL = Duration.ofMinutes(1);
    static final Duration MAX_INTERVAL = Duration.ofDays(7);
    private static final String FILE = "report-schedule.json";

    private final ReportService reportService;
    private final ReportProperties reportProperties;
    private final JsonFileStore fileStore;
    private Thread worker;
    private Instant nextRunAt;

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        restart(schedule(), reportProperties.schedule().initialDelay());
    }

    public Schedule schedule() {
        ReportProperties.Schedule configured = reportProperties.schedule();
        return fileStore.read(FILE, Schedule.class)
                .orElseGet(() -> new Schedule(configured.enabled(), configured.interval().toSeconds()));
    }

    public void update(Schedule schedule) {
        Duration interval = Duration.ofSeconds(schedule.intervalSeconds());
        if (interval.compareTo(MIN_INTERVAL) < 0 || interval.compareTo(MAX_INTERVAL) > 0) {
            throw new IllegalArgumentException("The interval must be between 1 minute and 7 days");
        }
        fileStore.write(FILE, schedule);
        restart(schedule, interval);
    }

    public synchronized Instant nextRunAt() {
        return nextRunAt;
    }

    @Override
    public synchronized void destroy() {
        if (worker != null) {
            worker.interrupt();
        }
    }

    private synchronized void restart(Schedule schedule, Duration firstDelay) {
        destroy();
        nextRunAt = null;
        if (schedule.enabled()) {
            planNext(firstDelay);
            Duration interval = Duration.ofSeconds(schedule.intervalSeconds());
            worker = Thread.ofVirtual().name("report-scheduler").start(() -> repeat(firstDelay, interval));
        }
    }

    private void repeat(Duration firstDelay, Duration interval) {
        try {
            Thread.sleep(firstDelay);
            while (!Thread.currentThread().isInterrupted()) {
                reportService.start();
                reportService.await();
                planNext(interval);
                Thread.sleep(interval);
            }
        } catch (InterruptedException e) {
            log.debug("Report schedule stopped");
            Thread.currentThread().interrupt();
        }
    }

    private synchronized void planNext(Duration delay) {
        if (!Thread.currentThread().isInterrupted()) {
            nextRunAt = Instant.now().plus(delay);
        }
    }

    public record Schedule(boolean enabled, long intervalSeconds) {
    }
}
