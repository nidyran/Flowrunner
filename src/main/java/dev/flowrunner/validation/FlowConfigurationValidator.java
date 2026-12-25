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
package dev.flowrunner.validation;

import dev.flowrunner.properties.FlowDimension;
import dev.flowrunner.properties.FlowDimensionInstance;
import dev.flowrunner.properties.FlowProperties;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.util.Strings;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validates the dimension schema, then the configured instances against it.
 * Every error is collected before failing. Paths in error messages are qualified
 * by instance key (e.g. {@code environment[dev].application}), with {@code ?}
 * standing in for a missing key.
 */
@Component
@RequiredArgsConstructor
public class FlowConfigurationValidator {

    private static final String KEY_SEPARATOR = ".";
    private static final String MISSING = "?";

    private final FlowProperties flowProperties;

    public void validate() {
        validate(flowProperties.configuration());
    }

    /**
     * Validates instances that are not in use yet.
     */
    public void validate(List<FlowDimensionInstance> configuration) {
        List<String> errors = new ArrayList<>();
        validateSchema(flowProperties.dimensions(), Strings.EMPTY, List.of(), errors);
        validateConfiguration(flowProperties.dimensions(), configuration, Strings.EMPTY, errors);
        if (!errors.isEmpty()) {
            throw new FlowConfigurationValidationException(errors);
        }
    }

    private void validateSchema(
            List<FlowDimension> dimensions, String path, List<String> parentKeys, List<String> errors) {
        Set<String> seenKeys = new HashSet<>();
        for (FlowDimension dimension : dimensions) {
            String dimensionPath = path + keyOrPlaceholder(dimension.key());
            if (StringUtils.isBlank(dimension.key())) {
                errors.add("Missing dimension key in schema '%s'".formatted(dimensionPath));
            } else if (!seenKeys.add(dimension.key())) {
                errors.add("Duplicate dimension key in schema '%s'".formatted(dimensionPath));
            } else if (parentKeys.contains(dimension.key())) {
                errors.add("Repeated dimension key in schema '%s'".formatted(dimensionPath));
            }
            if (FlowDimension.RESERVED_KEYS.contains(StringUtils.defaultString(dimension.key()))) {
                errors.add("Reserved dimension key in schema '%s'".formatted(dimensionPath));
            }
            List<String> keys = new ArrayList<>(parentKeys);
            keys.add(dimension.key());
            validateSchema(dimension.children(), dimensionPath + KEY_SEPARATOR, keys, errors);
        }
    }

    private void validateConfiguration(
            List<FlowDimension> dimensions, List<FlowDimensionInstance> instances, String path, List<String> errors) {
        Map<String, FlowDimension> dimensionsByKey = indexByKey(dimensions);
        validateDimensionReferences(dimensionsByKey.keySet(), instances, path, errors);

        dimensionsByKey.forEach((dimensionKey, dimension) -> {
            String dimensionPath = path + dimensionKey;
            List<FlowDimensionInstance> matching = instances.stream()
                    .filter(instance -> dimensionKey.equals(instance.getDimension()))
                    .toList();

            if (matching.isEmpty()) {
                if (dimension.required()) {
                    errors.add("Missing required dimension '%s'".formatted(dimensionPath));
                } else {
                    validateConfiguration(dimension.children(), List.of(), dimensionPath + KEY_SEPARATOR, errors);
                }
            }

            validateInstanceKeys(matching, dimensionPath, errors);
            for (FlowDimensionInstance instance : matching) {
                validateConfiguration(
                        dimension.children(),
                        instance.getChildren(),
                        instancePath(dimensionPath, instance) + KEY_SEPARATOR,
                        errors);
            }
        });
    }

    private void validateDimensionReferences(
            Set<String> knownKeys, List<FlowDimensionInstance> instances, String path, List<String> errors) {
        for (FlowDimensionInstance instance : instances) {
            String instancePath = instancePath(path + keyOrPlaceholder(instance.getDimension()), instance);
            if (StringUtils.isBlank(instance.getDimension())) {
                errors.add("Missing dimension of instance '%s'".formatted(instancePath));
            } else if (!knownKeys.contains(instance.getDimension())) {
                errors.add("Unknown dimension of instance '%s'".formatted(instancePath));
            }
        }
    }

    private void validateInstanceKeys(List<FlowDimensionInstance> instances, String dimensionPath, List<String> errors) {
        Set<String> seenKeys = new HashSet<>();
        for (FlowDimensionInstance instance : instances) {
            String instancePath = instancePath(dimensionPath, instance);
            if (StringUtils.isBlank(instance.getKey())) {
                errors.add("Missing instance key '%s'".formatted(instancePath));
            } else {
                if (instance.getKey().contains(KEY_SEPARATOR)) {
                    errors.add("Dot in instance key '%s'".formatted(instancePath));
                }
                if (!seenKeys.add(instance.getKey())) {
                    errors.add("Duplicate instance key '%s'".formatted(instancePath));
                }
            }
        }
    }

    /**
     * Keeps the first of any duplicate dimensions and skips those without a key;
     * both are already reported by the schema validation.
     */
    private Map<String, FlowDimension> indexByKey(List<FlowDimension> dimensions) {
        Map<String, FlowDimension> dimensionsByKey = new LinkedHashMap<>();
        dimensions.stream()
                .filter(dimension -> StringUtils.isNotBlank(dimension.key()))
                .forEach(dimension -> dimensionsByKey.putIfAbsent(dimension.key(), dimension));
        return dimensionsByKey;
    }

    private String instancePath(String dimensionPath, FlowDimensionInstance instance) {
        return "%s[%s]".formatted(dimensionPath, keyOrPlaceholder(instance.getKey()));
    }

    private String keyOrPlaceholder(String key) {
        return StringUtils.defaultIfBlank(key, MISSING);
    }
}
