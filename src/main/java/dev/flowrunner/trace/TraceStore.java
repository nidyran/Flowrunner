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
package dev.flowrunner.trace;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps the spans of the latest traces in memory.
 */
@Component
public class TraceStore {

    private static final int MAX_TRACES = 200;
    private static final int MAX_SPANS = 2000;

    private final Map<String, List<TraceSpan>> traces = new LinkedHashMap<>();

    /**
     * Expects the trace of a request about to be sent. Spans of any other trace are ignored, because services report
     * all their work, not only what flows cause.
     */
    public synchronized void expect(String traceId) {
        traces.put(traceId, new ArrayList<>());
        while (traces.size() > MAX_TRACES) {
            traces.remove(traces.keySet().iterator().next());
        }
    }

    public synchronized void add(List<TraceSpan> spans) {
        for (TraceSpan span : spans) {
            List<TraceSpan> trace = traces.get(span.traceId());
            if (trace != null && trace.size() < MAX_SPANS) {
                trace.add(span);
            }
        }
    }

    /**
     * Spans received so far, in the order they started.
     */
    public synchronized List<TraceSpan> find(String traceId) {
        return traces.getOrDefault(traceId, List.of()).stream()
                .sorted(Comparator.comparingLong(TraceSpan::startEpochNanos))
                .toList();
    }

    /**
     * The latest traces first.
     */
    public synchronized List<TraceSummary> findAll() {
        return traces.entrySet().stream()
                .map(trace -> TraceSummary.of(trace.getKey(), trace.getValue()))
                .toList()
                .reversed();
    }
}
