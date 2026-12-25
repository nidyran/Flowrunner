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
package dev.flowrunner.api;

import dev.flowrunner.execution.FlowExecution;
import dev.flowrunner.logger.FlowExecutionLogger.LogEntry;
import dev.flowrunner.logger.FlowExecutionLogger.LogEntryType;
import org.apache.commons.lang3.StringUtils;

/**
 * Log entry in the feed of all executions.
 *
 * @param text beginning of the entry; the log of the execution has all of it
 */
public record FeedEntry(
        String executionId, String type, String path, long timestamp, LogEntryType kind, String text) {

    private static final int MAX_LENGTH = 300;

    static FeedEntry of(FlowExecution execution, LogEntry entry) {
        return new FeedEntry(
                execution.getId(),
                execution.getType(),
                execution.getPath().path(),
                entry.getTimestamp(),
                entry.getKind(),
                StringUtils.abbreviate(StringUtils.trimToEmpty(entry.getData()), MAX_LENGTH));
    }
}
