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
package dev.flowrunner.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.flowrunner.execution.DimensionPathResolver;
import dev.flowrunner.report.ReportScheduler;
import dev.flowrunner.validation.FlowConfigurationValidationException;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

/**
 * Covers {@link ConfigurationTools}: the configuration an agent reads can be sent back without losing its hidden
 * values, an invalid one is refused, and the schedule is changed.
 */
@SpringBootTest(properties = {
        "spring.config.location=classpath:/flow-test-execution.yaml",
        "flowrunner.storage.directory=target/flowrunner-storage/configuration-tools"
})
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class ConfigurationToolsTests {

    private final ConfigurationTools configurationTools;
    private final DimensionPathResolver pathResolver;
    private final JsonMapper jsonMapper;

    @Test
    void configurationIsSentBackWithoutLosingHiddenValues() {
        String instances = jsonMapper.writeValueAsString(configurationTools.getConfiguration().configuration());
        assertThat(instances).contains("***").doesNotContain("secret-of-carol");

        configurationTools.saveConfiguration(instances);

        assertThat(pathResolver.resolve(Map.of("application", "customer")).credentials().orElseThrow().password())
                .isEqualTo("secret-of-carol");
    }

    @Test
    void invalidConfigurationIsRefused() {
        assertThatThrownBy(() -> configurationTools.saveConfiguration("[]"))
                .isInstanceOf(FlowConfigurationValidationException.class);
    }

    @Test
    void scheduleIsChanged() {
        assertThat(configurationTools.setSchedule(false, 7200))
                .isEqualTo(new ReportScheduler.Schedule(false, 7200));
        assertThat(configurationTools.getSchedule().intervalSeconds()).isEqualTo(7200);
    }
}
