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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.flowrunner.handlers.DimensionPattern;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.util.Map;

/**
 * Covers {@link DimensionPathResolver} and {@link DimensionPath}:
 * <ul>
 *   <li>selected, blank and default values, down to the deepest configured level</li>
 *   <li>unknown values, unknown dimensions and missing required dimensions</li>
 *   <li>attributes inherited from the levels above, and overridden by the deeper ones</li>
 *   <li>merged tags, and patterns matched against the path</li>
 * </ul>
 */
@SpringBootTest(properties = "spring.config.location=classpath:/flow-test-execution.yaml")
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class DimensionPathTests {

    private final DimensionPathResolver resolver;

    @Test
    void selectsTheRequestedInstances() {
        DimensionPath path = resolver.resolve(
                Map.of("environment", "dev", "application", "customer", "channel", "mobile"));

        assertThat(path.path()).isEqualTo("dev.customer.mobile");
        assertThat(path.keysByDimension())
                .containsExactly(
                        Map.entry("environment", "dev"),
                        Map.entry("application", "customer"),
                        Map.entry("channel", "mobile"));
    }

    @Test
    void appliesDefaultsToAbsentAndBlankValues() {
        assertThat(resolver.resolve(Map.of("application", "customer", "channel", "")).path())
                .isEqualTo("dev.customer.web");
    }

    @Test
    void stopsWhereAnOptionalDimensionHasNoInstance() {
        assertThat(resolver.resolve(Map.of("application", "backoffice")).path()).isEqualTo("dev.backoffice");
    }

    @Test
    void rejectsUnknownValues() {
        assertThatThrownBy(() -> resolver.resolve(Map.of("environment", "prod")))
                .isInstanceOf(InvalidDimensionPathException.class)
                .hasMessage("Unknown value 'prod' for dimension 'environment'");
    }

    @Test
    void rejectsMissingRequiredDimensions() {
        assertThatThrownBy(() -> resolver.resolve(Map.of()))
                .isInstanceOf(InvalidDimensionPathException.class)
                .hasMessage("Missing value for dimension 'application'");
    }

    @Test
    void rejectsUnknownDimensions() {
        assertThatThrownBy(() -> resolver.resolve(Map.of("application", "customer", "region", "eu")))
                .isInstanceOf(InvalidDimensionPathException.class)
                .hasMessage("Unknown dimension 'region'");
    }

    @Test
    void inheritsAndOverridesAttributes() {
        DimensionPath backoffice = resolver.resolve(Map.of("application", "backoffice"));
        DimensionPath customer = resolver.resolve(Map.of("application", "customer"));

        assertThat(backoffice.version()).contains(9);
        assertThat(backoffice.isBrave()).isTrue();
        assertThat(backoffice.credentials()).contains(new Credentials("alice", "secret-of-alice"));
        assertThat(customer.version()).contains(5);
        assertThat(customer.isBrave()).isFalse();
        assertThat(customer.credentials()).contains(new Credentials("carol", "secret-of-carol"));
        assertThat(customer.attribute("missing")).isEmpty();
        assertThat(customer.tags()).containsExactly("eu", "retail");
    }

    @Test
    void credentialsNeverShowTheirPassword() {
        assertThat(new Credentials("alice", "secret-of-alice")).hasToString("Credentials[username=alice]");
    }

    @Test
    void matchesPatterns() {
        DimensionPath path = resolver.resolve(Map.of("application", "customer"));

        assertThat(path.matches(DimensionPattern.any().with("customer").build())).isTrue();
        assertThat(path.matches(DimensionPattern.any().with("customer").exact().build())).isFalse();
        assertThat(path.matches(DimensionPattern.any().with("backoffice").build())).isFalse();
    }

    @Test
    void listsEveryConfiguredPath() {
        assertThat(resolver.allPaths()).extracting(DimensionPath::path).containsExactly(
                "dev", "dev.customer", "dev.customer.web", "dev.customer.mobile", "dev.backoffice");
    }
}
