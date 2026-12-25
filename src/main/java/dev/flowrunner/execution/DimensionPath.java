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

import dev.flowrunner.properties.FlowDimensionInstance;
import org.apache.commons.lang3.StringUtils;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The dimension instances an execution runs against, from the root of the configured tree to the deepest selected one.
 */
public record DimensionPath(List<FlowDimensionInstance> instances) {

    public static final String BASE_URI = "base-uri";
    public static final String USERNAME = "username";
    public static final String PASSWORD = "password";
    public static final String VERSION = "version";
    public static final String TAGS = "tags";
    public static final String BRAVE = "brave";
    public static final String ENABLED = "enabled";

    public DimensionPath {
        instances = List.copyOf(instances);
    }

    /**
     * Dot-separated instance keys, the form matched by {@link dev.flowrunner.handlers.DimensionPattern}.
     */
    public String path() {
        return instances.stream().map(FlowDimensionInstance::getKey).collect(Collectors.joining("."));
    }

    /**
     * Instance keys by dimension key, from root to leaf.
     */
    public Map<String, String> keysByDimension() {
        Map<String, String> keys = new LinkedHashMap<>();
        instances.forEach(instance -> keys.put(instance.getDimension(), instance.getKey()));
        return keys;
    }

    /**
     * Metadata value of the deepest instance declaring it, so a channel can override the value of its application.
     */
    public Optional<String> attribute(String name) {
        return instances.reversed().stream()
                .map(instance -> instance.getMetadata().get(name))
                .filter(Objects::nonNull)
                .map(String::valueOf)
                .findFirst();
    }

    /**
     * Whether a flow declaring this pattern supports the path. Without any dimension, every flow is supported.
     */
    public boolean matches(String pattern) {
        return instances.isEmpty() || Pattern.matches(pattern, path());
    }

    public Optional<Integer> version() {
        return attribute(VERSION).map(Integer::valueOf);
    }

    /**
     * Comma-separated {@code tags} of every instance on the path, merged.
     */
    public Set<String> tags() {
        return instances.stream()
                .map(instance -> instance.getMetadata().get(TAGS))
                .filter(Objects::nonNull)
                .flatMap(tags -> Arrays.stream(String.valueOf(tags).split(",")))
                .map(String::trim)
                .filter(StringUtils::isNotEmpty)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /**
     * Whether flows may change the configuration of the systems behind this path.
     */
    public boolean isBrave() {
        return attribute(BRAVE).map(Boolean::parseBoolean).orElse(Boolean.FALSE);
    }

    /**
     * A level switched off can't be switched on again by a deeper one.
     */
    public boolean isEnabled() {
        return instances.stream().allMatch(DimensionPath::isSwitchedOn);
    }

    static boolean isSwitchedOn(FlowDimensionInstance instance) {
        Object enabled = instance.getMetadata().getOrDefault(ENABLED, Boolean.TRUE);
        return Boolean.parseBoolean(String.valueOf(enabled));
    }

    public void requireEnabled() {
        if (!isEnabled()) {
            throw new InvalidDimensionPathException(List.of("'%s' is disabled".formatted(path())));
        }
    }

    public Optional<Credentials> credentials() {
        return attribute(USERNAME).map(username -> new Credentials(username, attribute(PASSWORD).orElse(null)));
    }

    @Override
    public String toString() {
        return path();
    }
}
