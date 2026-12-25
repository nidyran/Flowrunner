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

import dev.flowrunner.properties.FlowDimension;
import dev.flowrunner.properties.FlowDimensionInstance;
import dev.flowrunner.properties.FlowProperties;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Turns one value per dimension (e.g. {@code environment=dev, application=customer}) into the matching path of
 * configured instances. A blank value counts as absent, and an absent value falls back to the dimension's default.
 */
@Component
@RequiredArgsConstructor
public class DimensionPathResolver {

    private final FlowProperties flowProperties;

    public DimensionPath resolve(Map<String, String> values) {
        Map<String, String> remaining = new LinkedHashMap<>();
        values.forEach((dimension, value) -> {
            if (StringUtils.isNotBlank(value)) {
                remaining.put(dimension, value);
            }
        });

        List<String> errors = new ArrayList<>();
        List<FlowDimensionInstance> path = new ArrayList<>();
        select(flowProperties.dimensions(), flowProperties.configuration(), remaining, path, errors);
        if (errors.isEmpty()) {
            remaining.keySet().forEach(dimension -> errors.add("Unknown dimension '%s'".formatted(dimension)));
        }
        if (!errors.isEmpty()) {
            throw new InvalidDimensionPathException(errors);
        }
        return new DimensionPath(path);
    }

    /**
     * Every enabled path of the configuration tree, parents before their children.
     */
    public List<DimensionPath> allPaths() {
        List<DimensionPath> paths = new ArrayList<>();
        collect(flowProperties.configuration(), List.of(), paths);
        return paths;
    }

    private void collect(
            List<FlowDimensionInstance> instances, List<FlowDimensionInstance> parents, List<DimensionPath> paths) {
        List<FlowDimensionInstance> enabled = instances.stream().filter(DimensionPath::isSwitchedOn).toList();
        for (FlowDimensionInstance instance : enabled) {
            List<FlowDimensionInstance> path = new ArrayList<>(parents);
            path.add(instance);
            paths.add(new DimensionPath(path));
            collect(instance.getChildren(), path, paths);
        }
    }

    private void select(
            List<FlowDimension> dimensions,
            List<FlowDimensionInstance> instances,
            Map<String, String> remaining,
            List<FlowDimensionInstance> path,
            List<String> errors) {
        List<FlowDimension> requested = dimensions.stream()
                .filter(dimension -> remaining.containsKey(dimension.key()))
                .toList();
        if (requested.size() > 1) {
            errors.add("Only one of the dimensions %s can be selected"
                    .formatted(requested.stream().map(FlowDimension::key).toList()));
            return;
        }
        if (requested.isEmpty()) {
            selectDefault(dimensions, instances, remaining, path, errors);
            return;
        }

        FlowDimension dimension = requested.getFirst();
        String value = remaining.remove(dimension.key());
        Optional<FlowDimensionInstance> selected = find(instances, dimension, value);
        if (selected.isPresent()) {
            descend(dimension, selected.get(), remaining, path, errors);
        } else {
            errors.add("Unknown value '%s' for dimension '%s'".formatted(value, dimension.key()));
        }
    }

    private void selectDefault(
            List<FlowDimension> dimensions,
            List<FlowDimensionInstance> instances,
            Map<String, String> remaining,
            List<FlowDimensionInstance> path,
            List<String> errors) {
        for (FlowDimension dimension : dimensions) {
            Optional<FlowDimensionInstance> selected = find(instances, dimension, dimension.defaultValue());
            if (selected.isPresent()) {
                descend(dimension, selected.get(), remaining, path, errors);
                return;
            }
        }
        dimensions.stream()
                .filter(FlowDimension::required)
                .forEach(dimension -> errors.add("Missing value for dimension '%s'".formatted(dimension.key())));
    }

    private void descend(
            FlowDimension dimension,
            FlowDimensionInstance selected,
            Map<String, String> remaining,
            List<FlowDimensionInstance> path,
            List<String> errors) {
        path.add(selected);
        select(dimension.children(), selected.getChildren(), remaining, path, errors);
    }

    private Optional<FlowDimensionInstance> find(
            List<FlowDimensionInstance> instances, FlowDimension dimension, String key) {
        return instances.stream()
                .filter(instance -> dimension.key().equals(instance.getDimension()))
                .filter(instance -> instance.getKey().equals(key))
                .findFirst();
    }
}
