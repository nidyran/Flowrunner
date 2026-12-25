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

import java.time.Instant;
import java.util.List;

/**
 * Figures of a suite. The success rate only counts the flows that ran.
 */
public record SuiteSummary(
        Instant startedAt,
        long durationMillis,
        int total,
        int passed,
        int failed,
        int skipped,
        int successRate,
        int totalRequests) {

    public static SuiteSummary of(Instant startedAt, long durationMillis, List<FlowReport> flows) {
        int failed = (int) flows.stream().filter(FlowReport::failed).count();
        int skipped = (int) flows.stream().filter(FlowReport::skipped).count();
        int passed = flows.size() - failed - skipped;
        int successRate = 100;
        if (passed + failed > 0) {
            successRate = 100 * passed / (passed + failed);
        }
        int requests = flows.stream().mapToInt(FlowReport::totalRequests).sum();
        return new SuiteSummary(startedAt, durationMillis, flows.size(), passed, failed, skipped, successRate, requests);
    }
}
