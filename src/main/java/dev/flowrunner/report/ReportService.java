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
import dev.flowrunner.suite.SuiteOptions;
import dev.flowrunner.suite.SuiteResult;
import dev.flowrunner.suite.SuiteRunner;
import dev.flowrunner.suite.SuiteSummary;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * Runs suites in the background, one at a time, and keeps their reports.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    private static final int MAX_PAGE_SIZE = 100;

    private final SuiteRunner suiteRunner;
    private final ReportWriter reportWriter;
    private final JsonFileStore fileStore;
    private final ReportProperties reportProperties;
    private final ApplicationEventPublisher eventPublisher;
    private final AtomicInteger completedFlows = new AtomicInteger();
    private Thread current;

    /**
     * @return whether a report was started, false when one is already in progress
     */
    public synchronized boolean start() {
        return start(false, null);
    }

    /**
     * @param stopOnFailure whether the first failed flow ends the suite
     * @param resumeFrom    type of the first flow to run, or null to run them all
     * @return whether a report was started, false when one is already in progress
     */
    public synchronized boolean start(boolean stopOnFailure, String resumeFrom) {
        suiteRunner.requirePlanned(resumeFrom);
        if (isRunning()) {
            return false;
        }
        completedFlows.set(0);
        current = Thread.ofVirtual().name("report").start(() -> generate(stopOnFailure, resumeFrom));
        return true;
    }

    /**
     * Stops the report in progress, which is then not stored.
     *
     * @return whether there was one
     */
    public synchronized boolean cancel() {
        if (!isRunning()) {
            return false;
        }
        current.interrupt();
        return true;
    }

    public synchronized boolean isRunning() {
        return current != null && current.isAlive();
    }

    public int completedFlows() {
        return completedFlows.get();
    }

    /**
     * Waits for the report in progress, if any.
     */
    public void await() throws InterruptedException {
        Thread running;
        synchronized (this) {
            running = current;
        }
        if (running != null) {
            running.join();
        }
    }

    /**
     * Runs the suite on the current thread and stores its report.
     */
    public StoredReport generate(SuiteOptions options) {
        return store(suiteRunner.run(options));
    }

    public ReportPage list(int page, int size) {
        int pageSize = Math.clamp(size, 1, MAX_PAGE_SIZE);
        List<String> names = names();
        long offset = (long) Math.max(page, 0) * pageSize;
        List<StoredReport> items = names.stream().skip(offset).limit(pageSize).map(this::read).toList();
        return new ReportPage(items, Math.max(page, 0), pageSize, names.size(), offset + pageSize < names.size());
    }

    public Path latest(String extension) {
        return names().stream()
                .findFirst()
                .map(name -> file(name, extension))
                .orElseThrow(() -> new NoSuchElementException("No report yet"));
    }

    /**
     * File of a stored report. The name is looked up among the stored ones, never used as a path.
     */
    public Path find(String name, String extension) {
        return names().stream()
                .filter(name::equals)
                .findFirst()
                .map(found -> file(found, extension))
                .orElseThrow(() -> new NoSuchElementException("Unknown report '%s'".formatted(name)));
    }

    private void generate(boolean stopOnFailure, String resumeFrom) {
        try {
            SuiteResult result = suiteRunner.run(
                    new SuiteOptions(stopOnFailure, resumeFrom, report -> completedFlows.incrementAndGet()));
            if (Thread.interrupted()) {
                log.info("Report cancelled after {} flows", result.flows().size());
            } else {
                store(result);
            }
        } catch (RuntimeException e) {
            log.error("Report failed", e);
        }
    }

    private StoredReport store(SuiteResult result) {
        StoredReport report = new StoredReport(reportWriter.write(result), result.summary());
        log.info("Report '{}' stored: {}", report.name(), report.summary());
        deleteOldest();
        eventPublisher.publishEvent(new ReportCompletedEvent(report));
        return report;
    }

    @SneakyThrows
    private void deleteOldest() {
        for (String name : names().stream().skip(Math.max(1, reportProperties.maxReports())).toList()) {
            for (String extension : List.of(ReportWriter.HTML, ReportWriter.JUNIT, ReportWriter.SUMMARY)) {
                Files.deleteIfExists(file(name, extension));
            }
        }
    }

    /**
     * Names of the stored reports, latest first.
     */
    @SneakyThrows
    private List<String> names() {
        try (Stream<Path> files = Files.list(fileStore.directory(ReportWriter.DIRECTORY))) {
            return files.map(file -> file.getFileName().toString())
                    .filter(file -> file.startsWith("report-") && file.endsWith(ReportWriter.SUMMARY))
                    .map(file -> file.substring(0, file.length() - ReportWriter.SUMMARY.length()))
                    .sorted(Comparator.reverseOrder())
                    .toList();
        }
    }

    private StoredReport read(String name) {
        String summary = ReportWriter.DIRECTORY + "/" + name + ReportWriter.SUMMARY;
        return new StoredReport(name, fileStore.read(summary, SuiteSummary.class).orElseThrow());
    }

    private Path file(String name, String extension) {
        return fileStore.directory(ReportWriter.DIRECTORY).resolve(name + extension);
    }
}
