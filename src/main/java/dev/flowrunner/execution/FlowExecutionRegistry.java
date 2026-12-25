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

import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Running executions, and the latest finished ones so that their outcome can still be read.
 */
@Component
public class FlowExecutionRegistry {

    static final int MAX_FINISHED = 100;

    private final Map<String, FlowExecution> executions = new ConcurrentHashMap<>();
    // Never blocks a flow: a listener that is too slow misses the start of an execution
    private final Sinks.Many<FlowExecution> started = Sinks.many().multicast().directBestEffort();

    void add(FlowExecution execution) {
        executions.put(execution.getId(), execution);
        announce(execution);
        executions.values().stream()
                .filter(candidate -> candidate.getStatus() != FlowStatus.RUNNING)
                .sorted(Comparator.comparing(FlowExecution::getCompletedAt).reversed())
                .skip(MAX_FINISHED)
                .map(FlowExecution::getId)
                .forEach(executions::remove);
    }

    public Optional<FlowExecution> find(String id) {
        return Optional.ofNullable(executions.get(id));
    }

    /**
     * Most recent first.
     */
    public List<FlowExecution> findAll() {
        return executions.values().stream()
                .sorted(Comparator.comparing(FlowExecution::getStartedAt).reversed())
                .toList();
    }

    /**
     * The executions in progress, then every new one as it starts.
     */
    public Flux<FlowExecution> follow() {
        Flux<FlowExecution> running = Flux.defer(() -> Flux.fromStream(
                findAll().reversed().stream().filter(execution -> execution.getStatus() == FlowStatus.RUNNING)));
        // Listening comes first, and removing doubles last, so that none is missed in between
        return Flux.merge(started.asFlux().onBackpressureBuffer(), running).distinct(FlowExecution::getId);
    }

    private synchronized void announce(FlowExecution execution) {
        started.tryEmitNext(execution);
    }
}
