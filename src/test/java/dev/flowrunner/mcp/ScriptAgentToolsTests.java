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

import dev.flowrunner.script.StoredScript;
import dev.flowrunner.stats.StatsService;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

/**
 * Covers the agent tools that check and delete scripts when they are editable, and the one that reads statistics.
 */
@SpringBootTest(properties = {
        "spring.config.location=classpath:/flow-test-execution.yaml",
        "flowrunner.scripts.editable=true",
        "flowrunner.storage.directory=target/flowrunner-storage/script-agent-tools"
})
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class ScriptAgentToolsTests {

    private final FlowTools flowTools;
    private final StatsService statsService;

    @Test
    void scriptIsCheckedWithoutBeingSaved() {
        assertThat(flowTools.validateScript("flow(type: 'checked') { }")).isEmpty();
        assertThat(flowTools.validateScript("def a = 1")).containsExactly("A script must call flow(...) { }");
        assertThat(flowTools.listScripts()).extracting(StoredScript::type).doesNotContain("checked");
    }

    @Test
    void savedScriptIsDeleted() {
        flowTools.saveScript("flow(type: 'short-lived') { }", null);
        assertThat(flowTools.listScripts()).extracting(StoredScript::type).contains("short-lived");

        flowTools.deleteScript("short-lived");
        assertThat(flowTools.listScripts()).extracting(StoredScript::type).doesNotContain("short-lived");
    }

    @Test
    void statisticsAreThoseOfTheApplication() {
        assertThat(flowTools.getStatistics()).isEqualTo(statsService.snapshot());
    }
}
