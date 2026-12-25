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

import dev.flowrunner.logger.FlowExecutionLogger;

import java.time.Duration;

/**
 * Cancels the flow running on the current thread when it takes too long. Never interrupts the thread once closed.
 */
final class ExecutionWatchdog implements AutoCloseable {

    private final FlowExecutionLogger.Logger logger;
    private final Thread flowThread = Thread.currentThread();
    private final Thread watcher;
    private boolean closed;

    ExecutionWatchdog(FlowExecutionLogger.Logger logger, Duration timeout) {
        this.logger = logger;
        this.watcher = Thread.ofVirtual().start(() -> watch(timeout));
    }

    private void watch(Duration timeout) {
        try {
            Thread.sleep(timeout);
            expire(timeout);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private synchronized void expire(Duration timeout) {
        if (!closed) {
            logger.cancel("Flow stopped after exceeding the time limit of %d ms".formatted(timeout.toMillis()));
            flowThread.interrupt();
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        watcher.interrupt();
    }
}
