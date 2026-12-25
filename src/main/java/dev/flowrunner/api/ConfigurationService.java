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

import dev.flowrunner.properties.FlowDimensionInstance;
import dev.flowrunner.properties.FlowProperties;
import dev.flowrunner.storage.JsonFileStore;
import dev.flowrunner.validation.FlowConfigurationValidator;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Replaces the dimension instances at runtime. Saved ones survive restarts and win over the properties.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConfigurationService {

    private static final String FILE = "configuration.json";

    private final FlowProperties flowProperties;
    private final FlowConfigurationValidator validator;
    private final JsonFileStore fileStore;

    @PostConstruct
    void load() {
        fileStore.read(FILE, SavedConfiguration.class).ifPresent(saved -> {
            log.info("Using the dimension instances saved in the storage directory instead of those of the properties");
            flowProperties.replaceConfiguration(saved.instances());
        });
    }

    /**
     * Values hidden from the client come back as {@link ConfigurationMasker#MASK}, and keep their current value.
     */
    public synchronized void save(List<FlowDimensionInstance> instances) {
        restoreHidden(instances, flowProperties.configuration());
        validator.validate(instances);
        fileStore.write(FILE, new SavedConfiguration(instances));
        flowProperties.replaceConfiguration(instances);
    }

    private void restoreHidden(List<FlowDimensionInstance> instances, List<FlowDimensionInstance> current) {
        for (FlowDimensionInstance instance : instances) {
            FlowDimensionInstance former = current.stream()
                    .filter(candidate -> Objects.equals(candidate.getDimension(), instance.getDimension()))
                    .filter(candidate -> Objects.equals(candidate.getKey(), instance.getKey()))
                    .findFirst()
                    .orElseGet(FlowDimensionInstance::new);
            instance.setMetadata(restoreHidden(instance.getMetadata(), former.getMetadata()));
            restoreHidden(instance.getChildren(), former.getChildren());
        }
    }

    private Map<String, Object> restoreHidden(Map<?, ?> values, Map<?, ?> current) {
        Map<String, Object> restored = new LinkedHashMap<>();
        values.forEach((key, value) -> restored.put(String.valueOf(key), restoreHidden(value, current.get(key))));
        return restored;
    }

    private Object restoreHidden(Object value, Object current) {
        if (ConfigurationMasker.MASK.equals(value)) {
            return Optional.ofNullable(current)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "A hidden value has no current value to keep, enter it again"));
        }
        if (value instanceof Map<?, ?> nested) {
            if (current instanceof Map<?, ?> currentNested) {
                return restoreHidden(nested, currentNested);
            }
            return restoreHidden(nested, Map.of());
        }
        return value;
    }

    public record SavedConfiguration(List<FlowDimensionInstance> instances) {
    }
}
