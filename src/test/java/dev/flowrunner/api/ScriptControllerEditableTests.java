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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.flowrunner.execution.FlowExecution;
import dev.flowrunner.execution.FlowExecutionRegistry;
import dev.flowrunner.execution.FlowStatus;
import dev.flowrunner.script.InvalidScriptException;
import dev.flowrunner.script.ScriptAccessException;
import dev.flowrunner.script.StoredScript;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.time.Duration;
import java.util.Map;

/**
 * Covers {@link ScriptController} when scripts are editable: they are validated, saved, run without being saved and deleted, but only for requests addressed to an allowed host.
 */
@SpringBootTest(properties = {
        "spring.config.location=classpath:/flow-test-execution.yaml",
        "flowrunner.scripts.editable=true",
        "flowrunner.storage.directory=target/flowrunner-storage/scripts-api-Editable"
})
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class ScriptControllerEditableTests {

    private static final String HOST = "localhost:8080";
    private static final Map<String, String> CUSTOMER = Map.of("application", "customer");

    private final ScriptController scriptController;
    private final FlowExecutionRegistry executionRegistry;

    @Test
    void scriptIsSavedListedAndDeleted() {
        ScriptDraft draft = new ScriptDraft("flow(type: 'from-api') { }", null, null);
        scriptController.validate(HOST, draft);
        assertThat(scriptController.list(HOST)).isEmpty();

        scriptController.save(HOST, draft);
        assertThat(scriptController.list(HOST)).extracting(StoredScript::type).containsExactly("from-api");

        scriptController.delete(HOST, "from-api");
        assertThat(scriptController.list(HOST)).isEmpty();
    }

    @Test
    void draftRunsWithoutBeingSaved() throws InterruptedException {
        String id = scriptController
                .run(HOST, CUSTOMER, new ScriptDraft("flow(type: 'draft') { check params.a == '1', 'a' }", null, Map.of("a", "1")))
                .getHeaders()
                .getFirst(FlowExecutorController.EXECUTION_ID);
        FlowExecution execution = executionRegistry.find(id).orElseThrow();

        assertThat(execution.await(Duration.ofSeconds(20))).isTrue();
        assertThat(execution.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
        assertThat(scriptController.list(HOST)).isEmpty();
    }

    @Test
    void invalidDraftsAreRefused() {
        assertThatThrownBy(() -> scriptController.validate(HOST, new ScriptDraft("1 + 1", null, null)))
                .isInstanceOf(InvalidScriptException.class);
    }

    @Test
    void otherHostsAreRefused() {
        assertThatThrownBy(() -> scriptController.save("attacker.example:8080", new ScriptDraft("", null, null)))
                .isInstanceOf(ScriptAccessException.class)
                .hasMessage("Host not listed in flowrunner.scripts.allowed-hosts");
        assertThatThrownBy(() -> scriptController.list("attacker.example"))
                .isInstanceOf(ScriptAccessException.class);
    }
}
