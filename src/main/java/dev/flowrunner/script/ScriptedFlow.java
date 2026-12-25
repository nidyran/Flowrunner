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
package dev.flowrunner.script;

import dev.flowrunner.handlers.FlowRunnerHandler;
import groovy.lang.Closure;
import lombok.RequiredArgsConstructor;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * A flow written as a Groovy script.
 */
@RequiredArgsConstructor
public class ScriptedFlow implements FlowRunnerHandler {

    private final ScriptMetadata metadata;
    private final Closure<?> body;
    private final ScriptTools tools;

    @Override
    public void run(Map<String, String> parameters) {
        Closure<?> execution = (Closure<?>) body.clone();
        execution.setDelegate(new ScriptRun(tools, withDefaults(parameters)));
        execution.setResolveStrategy(Closure.DELEGATE_FIRST);
        execution.call();
    }

    @Override
    public String type() {
        return metadata.type();
    }

    @Override
    public String friendlyName() {
        return metadata.name();
    }

    @Override
    public String module() {
        return metadata.module();
    }

    @Override
    public String description() {
        return metadata.description();
    }

    @Override
    public String supportedDimensionsPattern() {
        return metadata.supports();
    }

    @Override
    public Map<String, String> getSupportedParameters() {
        Map<String, String> descriptions = new LinkedHashMap<>();
        metadata.params().forEach((name, parameter) -> descriptions.put(name, parameter.description()));
        return descriptions;
    }

    @Override
    public boolean manual() {
        return metadata.manual();
    }

    @Override
    public boolean authenticated() {
        return metadata.authenticated();
    }

    @Override
    public boolean incognito() {
        return metadata.incognito();
    }

    @Override
    public boolean isolated() {
        return metadata.isolated();
    }

    @Override
    public int sinceVersion() {
        return metadata.sinceVersion();
    }

    @Override
    public int untilVersion() {
        return metadata.untilVersion();
    }

    @Override
    public Set<String> tags() {
        return metadata.tags();
    }

    private Map<String, String> withDefaults(Map<String, String> parameters) {
        Map<String, String> values = new LinkedHashMap<>(parameters);
        metadata.params().forEach((name, parameter) -> {
            if (parameter.defaultValue() != null) {
                values.putIfAbsent(name, parameter.defaultValue());
            }
            if (parameter.required() && !values.containsKey(name)) {
                throw new IllegalArgumentException("Missing parameter '%s'".formatted(name));
            }
        });
        return values;
    }
}
