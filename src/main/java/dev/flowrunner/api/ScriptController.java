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
import dev.flowrunner.logger.FlowExecutionLogger;
import dev.flowrunner.script.StoredScript;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

/**
 * Edits and runs flow scripts, when the configuration allows it.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/scripts")
public class ScriptController {

    private final ScriptService scriptService;

    @GetMapping
    public List<StoredScript> list(@RequestHeader("Host") String host) {
        return scriptService.list(host);
    }

    @PostMapping(value = "/validate", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> validate(@RequestHeader("Host") String host, @RequestBody ScriptDraft draft) {
        scriptService.validate(host, draft);
        return ResponseEntity.noContent().build();
    }

    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public StoredScript save(@RequestHeader("Host") String host, @RequestBody ScriptDraft draft) {
        return scriptService.save(host, draft);
    }

    @DeleteMapping("/{type}")
    public ResponseEntity<Void> delete(@RequestHeader("Host") String host, @PathVariable String type) {
        scriptService.delete(host, type);
        return ResponseEntity.noContent().build();
    }

    /**
     * Runs a script without saving it, on the dimensions given as query parameters.
     */
    @PostMapping(
            value = "/run",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<FlowExecutionLogger.LogEntry>> run(
            @RequestHeader("Host") String host,
            @RequestParam Map<String, String> parameters,
            @RequestBody ScriptDraft draft) {
        FlowExecution execution = scriptService.run(host, parameters, draft);
        return ResponseEntity.ok()
                .header(FlowExecutorController.EXECUTION_ID, execution.getId())
                .body(execution.stream());
    }
}
