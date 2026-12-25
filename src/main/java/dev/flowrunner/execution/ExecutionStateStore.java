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

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authenticated sessions shared between flows, one per user and dimension path. Callers always get and store copies.
 */
@Component
public class ExecutionStateStore {

    private final Map<Key, ExecutionState> states = new ConcurrentHashMap<>();

    public Optional<ExecutionState> find(DimensionPath path, Credentials credentials) {
        return Optional.ofNullable(states.get(Key.of(path, credentials))).map(ExecutionState::duplicate);
    }

    public void save(ExecutionState state) {
        states.put(Key.of(state.getPath(), state.getCredentials()), state.duplicate());
    }

    public void remove(ExecutionState state) {
        states.remove(Key.of(state.getPath(), state.getCredentials()));
    }

    public List<ExecutionState> findAll() {
        return states.values().stream().map(ExecutionState::duplicate).toList();
    }

    public void clear() {
        states.clear();
    }

    private record Key(String path, Optional<Credentials> credentials) {

        static Key of(DimensionPath path, Credentials credentials) {
            return new Key(path.path(), Optional.ofNullable(credentials));
        }
    }
}
