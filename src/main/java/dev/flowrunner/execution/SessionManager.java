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
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Lets a flow choose the session it acts in: log in, change user, start over, or move to another dimension path.
 */
@Component
@RequiredArgsConstructor
public class SessionManager {

    private final ObjectProvider<FlowAuthenticator> authenticators;
    private final ExecutionStateStore stateStore;
    private final DimensionPathResolver pathResolver;

    /**
     * Opens the context of a flow on the current thread.
     */
    public ExecutionContext open(DimensionPath path, Map<String, String> parameters, SessionMode mode) {
        ExecutionContext context = new ExecutionContext(Map.copyOf(parameters), mode);
        ExecutionContext.activate(context);
        if (mode == SessionMode.INCOGNITO) {
            context.setState(newState(path));
        } else {
            enter(path);
        }
        return context;
    }

    /**
     * Logs the current user in unless the session already is. Without an authenticator for the path, nothing happens.
     */
    public void join() {
        ExecutionState state = ExecutionContext.current().getState();
        if (state.isAuthenticated()) {
            return;
        }
        findAuthenticator(state).ifPresent(authenticator -> logIn(state, authenticator));
    }

    /**
     * Logs the current user in again, after the target system refused a login that expired or was revoked. A login
     * another flow renewed in the meantime is used instead. Returns false when the session has no login to renew.
     */
    public boolean renew() {
        ExecutionState state = ExecutionContext.current().getState();
        Optional<FlowAuthenticator> authenticator = findAuthenticator(state);
        if (!state.isAuthenticated() || authenticator.isEmpty()) {
            return false;
        }
        FlowExecutionLogger.warn("The login on '%s' is no longer accepted, renewing it".formatted(state.getPath()));
        state.forgetLogin();
        logIn(state, authenticator.get());
        return true;
    }

    /**
     * Continues as another user on the same path.
     */
    public void join(Credentials credentials) {
        ExecutionContext context = ExecutionContext.current();
        ExecutionState blank = context.getState().withCredentials(credentials);
        if (context.getMode() == SessionMode.SHARED) {
            context.setState(stateStore.find(blank.getPath(), credentials).orElse(blank));
        } else {
            context.setState(blank);
        }
        join();
    }

    /**
     * Moves to another value of one dimension, keeping the others where the new branch also has them.
     */
    public void switchTo(String dimension, String key) {
        DimensionPath current = ExecutionContext.current().getPath();
        Map<String, String> values = current.keysByDimension();
        if (!values.containsKey(dimension)) {
            throw new IllegalArgumentException(
                    "Dimension '%s' is not part of the current path '%s'".formatted(dimension, current));
        }
        values.put(dimension, key);
        switchTo(resolveNearest(dimension, values));
    }

    public void switchTo(DimensionPath path) {
        path.requireEnabled();
        FlowExecutionLogger.info("Switching to '%s'".formatted(path));
        enter(path);
    }

    /**
     * Replaces the current session with a blank one of the same user.
     */
    public void incognito() {
        ExecutionContext context = ExecutionContext.current();
        ExecutionState blank = context.getState().fresh();
        stateStore.find(blank.getPath(), blank.getCredentials())
                .map(ExecutionState::getLoginId)
                .ifPresent(blank::setLoginId);
        context.setState(blank);
    }

    /**
     * Forgets the current login, for this flow and for later ones.
     */
    public void logout() {
        stateStore.remove(ExecutionContext.current().getState());
        incognito();
    }

    private Optional<FlowAuthenticator> findAuthenticator(ExecutionState state) {
        return authenticators.orderedStream()
                .filter(candidate -> candidate.supports(state.getPath()))
                .findFirst();
    }

    /**
     * Shared logins are made one at a time: a flow that had to wait takes the login made meanwhile, unless it
     * is the one the flow left or that was refused.
     */
    private void logIn(ExecutionState state, FlowAuthenticator authenticator) {
        ExecutionContext context = ExecutionContext.current();
        if (context.getMode() != SessionMode.SHARED) {
            authenticate(state, authenticator);
            return;
        }
        stateStore.exclusively(state, () -> {
            Optional<ExecutionState> shared = stateStore.find(state.getPath(), state.getCredentials())
                    .filter(candidate -> !Objects.equals(candidate.getLoginId(), state.getLoginId()));
            if (shared.isPresent()) {
                state.takeLoginOf(shared.get());
                context.setState(state);
            } else {
                authenticate(state, authenticator);
                stateStore.save(state);
            }
        });
    }

    private void authenticate(ExecutionState state, FlowAuthenticator authenticator) {
        authenticator.authenticate(state);
        state.completeLogin();
    }

    private void enter(DimensionPath path) {
        ExecutionContext context = ExecutionContext.current();
        if (context.getMode() == SessionMode.ISOLATED) {
            context.setState(context.getPrivateStates().computeIfAbsent(path.path(), key -> newState(path)));
        } else {
            context.setState(stateStore
                    .find(path, path.credentials().orElse(null))
                    .orElseGet(() -> newState(path)));
        }
    }

    private DimensionPath resolveNearest(String dimension, Map<String, String> values) {
        try {
            return pathResolver.resolve(values);
        } catch (InvalidDimensionPathException e) {
            Map<String, String> upToDimension = new LinkedHashMap<>();
            for (Map.Entry<String, String> entry : values.entrySet()) {
                upToDimension.put(entry.getKey(), entry.getValue());
                if (entry.getKey().equals(dimension)) {
                    break;
                }
            }
            return pathResolver.resolve(upToDimension);
        }
    }

    private ExecutionState newState(DimensionPath path) {
        return new ExecutionState(path, path.credentials().orElse(null));
    }
}
