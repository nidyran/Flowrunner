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

import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.DimensionPathResolver;
import dev.flowrunner.execution.FlowExecution;
import dev.flowrunner.execution.FlowExecutor;
import dev.flowrunner.execution.FlowSupport;
import dev.flowrunner.handlers.FlowRunnerHandler;
import dev.flowrunner.handlers.FlowRunnerRegistry;
import dev.flowrunner.properties.SuiteProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Runs every non-manual flow on every path open to suites: the complete paths whose {@code suite} attribute is true.
 * Paths have to opt in, so that a suite never reaches a system nobody meant it to.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SuiteRunner {

    public static final String SUITE = "suite";

    private static final Duration FOREVER = Duration.ofDays(1);

    private final FlowRunnerRegistry flowRegistry;
    private final DimensionPathResolver pathResolver;
    private final FlowExecutor flowExecutor;
    private final SuiteProperties suiteProperties;

    public List<PlannedFlow> plan() {
        List<FlowRunnerHandler> handlers = flowRegistry.findAll().stream()
                .filter(handler -> !handler.manual())
                .toList();
        return pathResolver.allPaths().stream()
                .filter(this::isOpenToSuites)
                .flatMap(path -> handlers.stream()
                        .filter(handler -> FlowSupport.isSupported(handler, path))
                        .map(handler -> new PlannedFlow(handler, path)))
                .toList();
    }

    /**
     * Refuses a flow to resume from that would leave the suite empty, and so successful.
     */
    public void requirePlanned(String type) {
        if (StringUtils.isNotBlank(type) && resume(plan(), type).isEmpty()) {
            throw new IllegalArgumentException("Flow '%s' is not part of the suite".formatted(type));
        }
    }

    /**
     * Runs the suite and waits for its end. Interrupting the calling thread stops the flows in progress and returns
     * what ran so far.
     */
    public SuiteResult run(SuiteOptions options) {
        Instant startedAt = Instant.now();
        BlockingQueue<PlannedFlow> remaining = new LinkedBlockingQueue<>(resume(plan(), options.resumeFrom()));
        List<FlowReport> reports = new ArrayList<>();
        List<Thread> workers = new ArrayList<>();
        for (int i = 0; i < parallelism(options); i++) {
            workers.add(Thread.ofVirtual().name("suite-" + i).start(() -> work(remaining, reports, options)));
        }
        waitFor(workers);
        synchronized (reports) {
            long duration = Duration.between(startedAt, Instant.now()).toMillis();
            return new SuiteResult(SuiteSummary.of(startedAt, duration, reports), List.copyOf(reports));
        }
    }

    private void work(BlockingQueue<PlannedFlow> remaining, List<FlowReport> reports, SuiteOptions options) {
        PlannedFlow next = remaining.poll();
        while (next != null) {
            FlowReport report = run(next);
            synchronized (reports) {
                reports.add(report);
                options.onCompleted().accept(report);
            }
            if (Thread.currentThread().isInterrupted() || options.stopOnFailure() && report.failed()) {
                return;
            }
            next = remaining.poll();
        }
    }

    private FlowReport run(PlannedFlow planned) {
        FlowExecution execution = flowExecutor.start(planned.handler(), planned.path(), Map.of());
        try {
            execution.await(FOREVER);
        } catch (InterruptedException e) {
            execution.cancel();
            execution.awaitUninterruptibly();
            Thread.currentThread().interrupt();
        }
        log.info("Flow '{}' on '{}': {}", planned.handler().type(), planned.path(), execution.getStatus());
        return FlowReport.of(planned.handler(), execution);
    }

    private void waitFor(List<Thread> workers) {
        boolean interrupted = false;
        for (Thread worker : workers) {
            while (worker.isAlive()) {
                try {
                    worker.join();
                } catch (InterruptedException e) {
                    interrupted = true;
                    workers.forEach(Thread::interrupt);
                }
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private int parallelism(SuiteOptions options) {
        if (options.stopOnFailure()) {
            return 1;
        }
        return Math.max(1, suiteProperties.parallelism());
    }

    private List<PlannedFlow> resume(List<PlannedFlow> planned, String type) {
        if (StringUtils.isBlank(type)) {
            return planned;
        }
        return planned.stream().dropWhile(flow -> !type.equals(flow.handler().type())).toList();
    }

    private boolean isOpenToSuites(DimensionPath path) {
        return path.instances().getLast().getChildren().isEmpty()
                && path.attribute(SUITE).map(Boolean::parseBoolean).orElse(Boolean.FALSE);
    }
}
