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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

/**
 * Covers schema dimensions declared twice under the same parent: the repetition
 * is reported once and the configuration is validated against the first
 * declaration.
 * Startup validation is disabled so the context
 * boots and {@code validate()} is invoked directly.
 */
@SpringBootTest(
        properties = {
                "spring.config.location=classpath:/flow-test-schema-duplicate-key-invalid.yaml",
                "flowrunner.flow.validate-on-startup=false"
        })
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class FlowConfigurationValidatorSchemaDuplicateKeyTests {

    private final FlowConfigurationValidator flowConfigurationValidator;

    @Test
    void reportsSchemaDimensionsRepeatedAtTheSameLevel() {
        assertThatThrownBy(flowConfigurationValidator::validate)
                .isInstanceOf(FlowConfigurationValidationException.class)
                .satisfies(exception -> assertThat(exception.getMessage().lines().skip(1))
                        .containsExactly(
                                "Duplicate dimension key in schema 'environment.application'"));
    }
}
