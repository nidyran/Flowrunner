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
package dev.flowrunner.script;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.flowrunner.handlers.FlowNotFoundException;
import dev.flowrunner.handlers.FlowRunnerRegistry;
import dev.flowrunner.storage.JsonFileStore;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.NoSuchElementException;

/**
 * Covers {@link ScriptStore}: scripts are saved, overridden, restored and deleted along with the flow they register,
 * outdated changes and types of Java flows are refused, and files are found again at startup, invalid ones skipped.
 */
@SpringBootTest(properties = {
        "spring.config.location=classpath:/flow-test-execution.yaml",
        "flowrunner.scripts.location=classpath*:test-flows/**/*.groovy",
        "flowrunner.storage.directory=target/flowrunner-storage/scripts"
})
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class ScriptStoreTests {

    private static final String BUNDLED = "bundled-greeting";

    private final ScriptStore scriptStore;
    private final FlowRunnerRegistry flowRegistry;
    private final JsonFileStore fileStore;

    @AfterEach
    void deleteSavedScripts() {
        scriptStore.findAll().stream()
                .filter(script -> script.source() != ScriptSource.BUNDLED)
                .forEach(script -> scriptStore.delete(script.type()));
    }

    @Test
    void savedScriptBecomesAFlowUntilItIsDeleted() {
        StoredScript first = scriptStore.save("flow(type: 'saved', name: 'First') { }", null);
        assertThat(first.source()).isEqualTo(ScriptSource.SAVED);
        assertThat(flowRegistry.get("saved").friendlyName()).isEqualTo("First");

        scriptStore.save("flow(type: 'saved', name: 'Second') { }", first.revision());
        assertThat(flowRegistry.get("saved").friendlyName()).isEqualTo("Second");

        scriptStore.delete("saved");
        assertThatThrownBy(() -> flowRegistry.get("saved")).isInstanceOf(FlowNotFoundException.class);
        assertThatThrownBy(() -> scriptStore.get("saved"))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessage("Unknown script 'saved'");
    }

    @Test
    void outdatedChangesAreRefused() {
        String revision = scriptStore.save("flow(type: 'shared') { }", null).revision();
        scriptStore.save("flow(type: 'shared', name: 'Theirs') { }", revision);

        assertThatThrownBy(() -> scriptStore.save("flow(type: 'shared', name: 'Mine') { }", revision))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Script 'shared' was changed or created meanwhile, reload it first");
        assertThat(flowRegistry.get("shared").friendlyName()).isEqualTo("Theirs");
    }

    @Test
    void bundledScriptIsOverriddenThenRestored() {
        String revision = scriptStore.get(BUNDLED).revision();
        StoredScript override = scriptStore.save("flow(type: 'bundled-greeting', name: 'Mine') { }", revision);
        assertThat(override.source()).isEqualTo(ScriptSource.OVERRIDE);

        scriptStore.delete(BUNDLED);

        assertThat(scriptStore.get(BUNDLED).source()).isEqualTo(ScriptSource.BUNDLED);
        assertThat(flowRegistry.get(BUNDLED).friendlyName()).isEqualTo("Bundled greeting");
        assertThatThrownBy(() -> scriptStore.delete(BUNDLED))
                .hasMessage("Script 'bundled-greeting' is bundled and can't be deleted");
    }

    @Test
    void typesOfJavaFlowsAreRefused() {
        assertThatThrownBy(() -> scriptStore.save("flow(type: 'http-check') { }", null))
                .hasMessage("Flow type 'http-check' belongs to a Java flow");
        assertThat(fileStore.directory("flows").resolve("http-check.groovy")).doesNotExist();
    }

    @Test
    void filesAreLoadedAndInvalidOnesSkipped() throws IOException {
        Path folder = Files.createDirectories(fileStore.directory("flows").resolve("orders"));
        Path invalid = Files.writeString(folder.resolve("broken.groovy"), "flow(");
        Files.writeString(folder.resolve("nested.groovy"), "flow(type: 'nested') { }");
        try {
            scriptStore.reload();
            assertThat(scriptStore.get("nested").source()).isEqualTo(ScriptSource.SAVED);

            Files.delete(folder.resolve("nested.groovy"));
            scriptStore.reload();
            assertThatThrownBy(() -> flowRegistry.get("nested")).isInstanceOf(FlowNotFoundException.class);
        } finally {
            Files.delete(invalid);
        }
    }
}
