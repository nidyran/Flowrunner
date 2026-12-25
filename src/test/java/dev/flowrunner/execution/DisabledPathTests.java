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

import dev.flowrunner.logger.FlowExecutionLogger.LogEntry;
import dev.flowrunner.script.ScriptCompiler;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.time.Duration;
import java.util.Map;

/**
 * Covers the attribute {@code enabled}: nothing starts on a disabled path, a running flow can't move to it, it is not
 * listed, and a deeper level can't enable it again.
 */
@SpringBootTest(properties = "spring.config.location=classpath:/flow-test-disabled.yaml")
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class DisabledPathTests {

    private final FlowExecutor flowExecutor;
    private final ScriptCompiler scriptCompiler;
    private final DimensionPathResolver pathResolver;

    @Test
    void nothingStartsOnADisabledPath() {
        DimensionPath path = pathResolver.resolve(Map.of("environment", "old", "application", "shop"));

        assertThatThrownBy(() -> flowExecutor.start(
                scriptCompiler.compile("flow(type: 'any') { }"), path, Map.of()))
                .isInstanceOf(InvalidDimensionPathException.class)
                .hasMessage("'old.shop' is disabled");
    }

    @Test
    void runningFlowCantMoveToADisabledPath() throws InterruptedException {
        FlowExecution execution = flowExecutor.start(
                scriptCompiler.compile("flow(type: 'mover') { switchTo 'environment', 'old' }"),
                pathResolver.resolve(Map.of("environment", "dev")),
                Map.of());
        assertThat(execution.await(Duration.ofSeconds(20))).isTrue();

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.FAILED);
        assertThat(execution.getLogger().snapshot())
                .extracting(LogEntry::getData)
                .contains("InvalidDimensionPathException: 'old' is disabled");
    }

    @Test
    void onlyEnabledPathsAreListed() {
        assertThat(pathResolver.allPaths()).extracting(DimensionPath::path).containsExactly("dev", "dev.shop");
    }
}
