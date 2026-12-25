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
 * Covers instances whose dimension isn't declared at their level of the schema:
 * a misspelled dimension, a known dimension nested at the wrong level and an
 * instance below a leaf dimension are each reported, while a sibling instance of
 * a declared dimension is not.
 * Startup validation is disabled so the context
 * boots and {@code validate()} is invoked directly.
 */
@SpringBootTest(
        properties = {
                "spring.config.location=classpath:/flow-test-unknown-dimension-invalid.yaml",
                "flowrunner.flow.validate-on-startup=false"
        })
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class FlowConfigurationValidatorUnknownDimensionTests {

    private final FlowConfigurationValidator flowConfigurationValidator;

    @Test
    void reportsInstancesOfDimensionsNotDeclaredAtTheirLevel() {
        assertThatThrownBy(flowConfigurationValidator::validate)
                .isInstanceOf(FlowConfigurationValidationException.class)
                .satisfies(exception -> assertThat(exception.getMessage().lines().skip(1))
                        .containsExactly(
                                "Unknown dimension of instance 'environment[dev].aplication[customer]'",
                                "Unknown dimension of instance 'environment[dev].environment[nested]'",
                                "Unknown dimension of instance 'environment[dev].application[backoffice].channel[web]'"));
    }
}
