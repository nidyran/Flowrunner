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
import org.jspecify.annotations.NonNull;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * What the flow on the current thread runs with: its parameters and the session it currently acts in.
 */
@Getter
@RequiredArgsConstructor
public class ExecutionContext {

    private static final ThreadLocal<ExecutionContext> ACTIVE = new ThreadLocal<>();

    private final Map<String, String> parameters;
    private final SessionMode mode;
    private final Map<String, ExecutionState> privateStates = new HashMap<>();
    private ExecutionState state;

    public static @NonNull ExecutionContext current() {
        return Objects.requireNonNull(ACTIVE.get(), "No flow is running on the current thread");
    }

    public static void activate(ExecutionContext context) {
        ACTIVE.set(context);
    }

    public static void clear() {
        ACTIVE.remove();
    }

    /**
     * Continues in another session, whose secrets the log then hides.
     */
    public void setState(ExecutionState newState) {
        state = newState;
        FlowExecutionLogger.Logger logger = FlowExecutionLogger.getLogger();
        newState.getPath().instances().forEach(instance -> logger.hideSensitive(instance.getMetadata()));
        logger.hideSensitive(newState.getAttributes());
        logger.hide(newState.getAccessToken());
        if (newState.getCredentials() != null) {
            logger.hide(newState.getCredentials().password());
        }
    }

    public DimensionPath getPath() {
        return state.getPath();
    }
}
