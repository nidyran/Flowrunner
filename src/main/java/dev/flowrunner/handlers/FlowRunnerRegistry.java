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
package dev.flowrunner.handlers;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Flows by type: those declared as beans, fixed at startup, and those registered at runtime.
 */
@Component
public class FlowRunnerRegistry {

    private final Map<String, FlowRunnerHandler> handlers = new LinkedHashMap<>();
    private final Set<String> beanTypes;

    public FlowRunnerRegistry(ObjectProvider<FlowRunnerHandler> beans) {
        beans.orderedStream().forEach(handler -> {
            FlowRunnerHandler existing = handlers.putIfAbsent(handler.type(), handler);
            if (existing != null) {
                throw new IllegalStateException("Flow type '%s' is declared by both %s and %s"
                        .formatted(handler.type(), existing.getClass().getName(), handler.getClass().getName()));
            }
        });
        beanTypes = Set.copyOf(handlers.keySet());
    }

    public synchronized FlowRunnerHandler get(String type) {
        return Optional.ofNullable(handlers.get(type)).orElseThrow(() -> new FlowNotFoundException(type));
    }

    public synchronized List<FlowRunnerHandler> findAll() {
        return new ArrayList<>(handlers.values());
    }

    /**
     * Whether the type belongs to a bean, which can neither be replaced nor removed at runtime.
     */
    public boolean isBean(String type) {
        return beanTypes.contains(type);
    }

    /**
     * Adds a flow, or replaces one registered at runtime.
     */
    public synchronized void register(FlowRunnerHandler handler) {
        rejectBean(handler.type());
        handlers.put(handler.type(), handler);
    }

    public synchronized void unregister(String type) {
        rejectBean(type);
        handlers.remove(type);
    }

    private void rejectBean(String type) {
        if (isBean(type)) {
            throw new IllegalArgumentException("Flow type '%s' belongs to a Java flow".formatted(type));
        }
    }
}
