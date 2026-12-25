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

import static org.assertj.core.api.Assertions.assertThat;

import dev.flowrunner.properties.FlowDimensionInstance;
import dev.flowrunner.properties.FlowProperties;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

/**
 * Covers supplying the whole configuration from a
 * {@link PreLoadConfigurationVisitor}: with no
 * {@code flowrunner.flow.configuration} in YAML, the visitor adds the required
 * instance and startup validation passes.
 */
@SpringBootTest(properties = "spring.config.location=classpath:/flow-test-absent-configuration-invalid.yaml")
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class PreLoadConfigurationVisitorTests {

    private final FlowProperties flowProperties;

    @Test
    void canSupplyAnAbsentConfigurationBeforeValidation() {
        assertThat(flowProperties.configuration())
                .extracting(FlowDimensionInstance::getKey)
                .containsExactly("dev");
    }

    @TestConfiguration
    static class VisitorTestConfig {

        @Bean
        PreLoadConfigurationVisitor supplyEnvironment() {
            return configuration -> {
                FlowDimensionInstance environment = new FlowDimensionInstance();
                environment.setDimension("environment");
                environment.setKey("dev");
                configuration.add(environment);
            };
        }
    }
}
