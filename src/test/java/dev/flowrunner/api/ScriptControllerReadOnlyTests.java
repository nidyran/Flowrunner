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

import dev.flowrunner.script.ScriptAccessException;
import dev.flowrunner.script.StoredScript;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.util.Map;

/**
 * Covers {@link ScriptController} with its default configuration: scripts can be read, and nothing can compile, save, run or delete one.
 */
@SpringBootTest(properties = {
        "spring.config.location=classpath:/flow-test-execution.yaml",
        "flowrunner.scripts.location=classpath*:test-flows/**/*.groovy",
        "flowrunner.storage.directory=target/flowrunner-storage/scripts-api-ReadOnly"
})
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class ScriptControllerReadOnlyTests {

    private static final String HOST = "127.0.0.1:8080";
    private static final ScriptDraft DRAFT = new ScriptDraft("flow(type: 'draft') { }", null, Map.of());

    private final ScriptController scriptController;
    private final ApiExceptionHandler exceptionHandler;

    @Test
    void scriptsCanOnlyBeRead() {
        assertThat(scriptController.list(HOST)).extracting(StoredScript::type).containsExactly("bundled-greeting");

        assertThatThrownBy(() -> scriptController.validate(HOST, DRAFT)).isInstanceOf(ScriptAccessException.class);
        assertThatThrownBy(() -> scriptController.save(HOST, DRAFT)).isInstanceOf(ScriptAccessException.class);
        assertThatThrownBy(() -> scriptController.run(HOST, Map.of(), DRAFT)).isInstanceOf(ScriptAccessException.class);
        assertThatThrownBy(() -> scriptController.delete(HOST, "bundled-greeting"))
                .isInstanceOf(ScriptAccessException.class)
                .hasMessage("Scripts are read-only, unless flowrunner.scripts.editable is true");
    }

    @Test
    void refusalIsAForbiddenResponse() {
        assertThat(exceptionHandler.onForbidden(new ScriptAccessException("no")).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }
}
