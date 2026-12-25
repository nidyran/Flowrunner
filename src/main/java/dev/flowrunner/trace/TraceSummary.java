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

import java.util.Comparator;
import java.util.List;

/**
 * Trace as shown in a list.
 *
 * @param name           first work done for the request, empty until a service reports it
 * @param durationMicros from the start of the first span to the end of the last one
 */
public record TraceSummary(String traceId, String name, int spans, int errors, long durationMicros) {

    static TraceSummary of(String traceId, List<TraceSpan> spans) {
        if (spans.isEmpty()) {
            return new TraceSummary(traceId, "", 0, 0, 0);
        }
        TraceSpan first = spans.stream().min(Comparator.comparingLong(TraceSpan::startEpochNanos)).orElseThrow();
        long end = spans.stream()
                .mapToLong(span -> span.startEpochNanos() / 1_000 + span.durationMicros())
                .max()
                .orElseThrow();
        return new TraceSummary(
                traceId,
                "%s: %s".formatted(first.service(), first.name()),
                spans.size(),
                Math.toIntExact(spans.stream().filter(TraceSpan::error).count()),
                end - first.startEpochNanos() / 1_000);
    }
}
