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

import dev.flowrunner.execution.FlowExecution;
import dev.flowrunner.properties.ScriptProperties;
import dev.flowrunner.script.ScriptAccessException;
import dev.flowrunner.script.ScriptCompiler;
import dev.flowrunner.script.ScriptStore;
import dev.flowrunner.script.StoredScript;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * Guards the scripts: a request must be addressed to an allowed host, and anything compiling a script, which already
 * runs code, also needs scripts to be editable.
 */
@Service
@RequiredArgsConstructor
public class ScriptService {

    private final ScriptStore scriptStore;
    private final ScriptCompiler scriptCompiler;
    private final ScriptProperties scriptProperties;
    private final FlowExecutorService flowExecutorService;

    public List<StoredScript> list(String host) {
        requireAllowed(host);
        return scriptStore.findAll();
    }

    public void validate(String host, ScriptDraft draft) {
        requireEditable(host);
        scriptCompiler.compile(draft.script());
    }

    public StoredScript save(String host, ScriptDraft draft) {
        requireEditable(host);
        return scriptStore.save(draft.script(), draft.revision());
    }

    public void delete(String host, String type) {
        requireEditable(host);
        scriptStore.delete(type);
    }

    public FlowExecution run(String host, Map<String, String> parameters, ScriptDraft draft) {
        requireEditable(host);
        return flowExecutorService.runFlow(scriptCompiler.compile(draft.script()), parameters, draft.input());
    }

    private void requireEditable(String host) {
        requireAllowed(host);
        if (!scriptProperties.editable()) {
            throw new ScriptAccessException("Scripts are read-only, unless flowrunner.scripts.editable is true");
        }
    }

    private void requireAllowed(String host) {
        if (!scriptProperties.allowedHosts().contains(host.replaceFirst(":\\d+$", ""))) {
            throw new ScriptAccessException("Host not listed in flowrunner.scripts.allowed-hosts");
        }
    }
}
