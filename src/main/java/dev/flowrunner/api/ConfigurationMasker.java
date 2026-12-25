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
package dev.flowrunner.api;

import dev.flowrunner.properties.ApiProperties;
import dev.flowrunner.properties.FlowDimensionInstance;
import dev.flowrunner.properties.FlowProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Copies the configuration with the values of sensitive metadata hidden, so that it can leave the application.
 */
@Component
@RequiredArgsConstructor
public class ConfigurationMasker {

    public static final String MASK = "***";

    private final ApiProperties apiProperties;

    public FlowProperties mask(FlowProperties properties) {
        return new FlowProperties(properties.dimensions(), maskInstances(properties.configuration()));
    }

    private List<FlowDimensionInstance> maskInstances(List<FlowDimensionInstance> instances) {
        return instances.stream().map(this::maskInstance).toList();
    }

    private FlowDimensionInstance maskInstance(FlowDimensionInstance instance) {
        FlowDimensionInstance masked = new FlowDimensionInstance();
        masked.setDimension(instance.getDimension());
        masked.setKey(instance.getKey());
        masked.setName(instance.getName());
        masked.setMetadata(maskValues(instance.getMetadata()));
        masked.setChildren(maskInstances(instance.getChildren()));
        return masked;
    }

    private Map<String, Object> maskValues(Map<?, ?> values) {
        Map<String, Object> masked = new LinkedHashMap<>();
        values.forEach((key, value) -> masked.put(String.valueOf(key), maskValue(String.valueOf(key), value)));
        return masked;
    }

    private Object maskValue(String key, Object value) {
        if (isSensitive(key)) {
            return MASK;
        }
        if (value instanceof Map<?, ?> nested) {
            return maskValues(nested);
        }
        return value;
    }

    private boolean isSensitive(String key) {
        String normalized = normalize(key);
        return apiProperties.maskedKeys().stream().map(this::normalize).anyMatch(normalized::contains);
    }

    private String normalize(String key) {
        return key.toLowerCase(Locale.ROOT).replaceAll("[-_.]", "");
    }
}
