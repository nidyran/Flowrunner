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
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * A flow, a batch of flows or a single request running on its own thread.
 */
@Getter
@RequiredArgsConstructor
public class FlowExecution {

    private final String id = UUID.randomUUID().toString();
    private final FlowExecutionLogger.Logger logger = new FlowExecutionLogger.Logger();
    private final Instant startedAt = Instant.now();
    private final String type;
    private final DimensionPath path;
    private volatile FlowStatus status = FlowStatus.RUNNING;
    private volatile Instant completedAt;
    private boolean cancelled;
    private Thread thread;

    synchronized void start(Runnable task) {
        thread = Thread.ofVirtual().name("flow-" + id).start(task);
    }

    /**
     * Stops the execution at its next log entry. Has no effect once it is over.
     */
    public synchronized void cancel() {
        if (status == FlowStatus.RUNNING && !cancelled) {
            cancelled = true;
            logger.cancel("Execution cancelled by the user");
            thread.interrupt();
        }
    }

    public synchronized boolean isCancelled() {
        return cancelled;
    }

    synchronized void finish(FlowStatus finalStatus) {
        completedAt = Instant.now();
        status = finalStatus;
    }

    /**
     * Log entries from the start of the execution. Unsubscribing before the end cancels it.
     */
    public Flux<FlowExecutionLogger.LogEntry> stream() {
        return logger.getSink().asFlux().doOnCancel(this::cancel);
    }

    /**
     * Waits for the end of the execution.
     *
     * @return whether it ended in time
     */
    public boolean await(Duration timeout) throws InterruptedException {
        return thread.join(timeout);
    }

    /**
     * Waits for the end of the execution, even when the calling thread is interrupted meanwhile.
     */
    public void awaitUninterruptibly() {
        boolean interrupted = false;
        while (thread.isAlive()) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
