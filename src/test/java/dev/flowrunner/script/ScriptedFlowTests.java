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

import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.DimensionPathResolver;
import dev.flowrunner.execution.FlowExecution;
import dev.flowrunner.execution.FlowExecutor;
import dev.flowrunner.execution.FlowStatus;
import dev.flowrunner.logger.FlowExecutionLogger.LogEntry;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Covers flows written as Groovy scripts, against a small target API served by this test:
 * <ul>
 *   <li>requests, checks, values shared between steps, polling and running another flow</li>
 *   <li>reading every page of a list, and uploading generated files</li>
 *   <li>failed steps, continuing after a failure, and cancellation by the time limit while waiting</li>
 *   <li>defaults and missing parameters, switching dimension, and misspelt options</li>
 *   <li>scripts that can't be loaded, with all their errors</li>
 * </ul>
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.config.location=classpath:/flow-test-execution.yaml",
                "flowrunner.scripts.location=classpath*:test-flows/**/*.groovy"
        })
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class ScriptedFlowTests {

    private final ScriptCompiler scriptCompiler;
    private final FlowExecutor flowExecutor;
    private final DimensionPathResolver pathResolver;
    private final TargetApi targetApi;

    @LocalServerPort
    private int port;

    private DimensionPath path;

    @BeforeEach
    void targetThisApplication() {
        path = pathResolver.resolve(Map.of("application", "customer"));
        path.instances().getFirst().getMetadata().put("base-uri", "http://localhost:" + port);
        targetApi.calls = 0;
    }

    @Test
    void stepsShareTheValuesOfTheirRequests() throws InterruptedException {
        FlowExecution execution = run("""
                flow(type: 'orders', name: 'Orders') {
                    step('create', name: 'Create an order') {
                        def r = api POST, '/orders', body: [item: "book-${params.size}"], headers: ['X-Shop': 'main'], expect: [200]
                        save id: r.body.id
                        set item: r.body.item
                    }
                    step('read') {
                        def r = api GET, "/orders", query: [id: steps.create.id]
                        check r.status == 200, 'not found'
                        info "order ${r.body.id} is ${vars.item} in ${r.headers['x-shop'] ?: 'no header'}"
                    }
                }
                """, Map.of("size", "2"));

        assertThat(messages(execution))
                .contains("Step 'create' passed", "order 7 is book-2@main in no header", "Step 'read' passed");
        assertThat(execution.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
    }

    @Test
    void fakeDataIsTheSameForTheSameSeed() throws InterruptedException {
        String script = "flow(type: 'fake') { info \"hello ${fake.name().firstName()}\" }";
        List<String> first = messages(run(script, Map.of("seed", "42")));

        assertThat(first).contains("Fake data seed: 42").anyMatch(message -> message.matches("hello \\S.*"));
        assertThat(messages(run(script, Map.of("seed", "42"))))
                .containsAll(first.stream().filter(message -> message.startsWith("hello")).toList());
    }

    @Test
    void everyPageIsReadUntilAShorterOne() throws InterruptedException {
        FlowExecution execution = run("""
                flow(type: 'paging') {
                    def all = apiPages(GET, '/items', items: '/content', pageSize: 2)
                    info "items ${all*.id}"
                    info "at most ${apiPages(GET, '/items', items: '/content', pageSize: 2, maxPages: 1).size()}"
                }
                """, Map.of());

        assertThat(messages(execution))
                .contains("items [0, 1, 2, 3, 4]", "at most 2", "Stopped after 1 pages, there may be more");
    }

    @Test
    void misconfiguredPagingIsReported() throws InterruptedException {
        assertThat(messages(run("flow(type: 'same') { info apiPages(GET, '/items', items: '/content', "
                + "page: 'offset', size: 'size', pageSize: 2).size() }", Map.of())))
                .contains("The API returned the same page twice: check the parameter 'offset'", "2");
        assertThat(messages(run("flow(type: 'nowhere') { apiPages(GET, '/items', items: '/data') }", Map.of())))
                .contains("IllegalStateException: The page holds no array at '/data'");
        assertThat(messages(run("flow(type: 'empty') { apiPages(GET, '/items', pageSize: 0) }", Map.of())))
                .contains("IllegalArgumentException: The page size and the maximum of pages must be at least 1");
    }

    @Test
    void generatedFilesAreUploadedAndLinked() throws InterruptedException {
        FlowExecution execution = run("""
                flow(type: 'upload') {
                    [file('png', width: 20, height: 10), file('jpeg'), file('txt', text: 'hello', size: 12), file('pdf', text: 'a (b)', size: 5000)].each {
                        def r = api POST, '/upload', parts: [document: it]
                        info "received ${r.body.name} ${r.body.type} ${r.body.size >= 5000} ${r.body.start}"
                    }
                    attach file('txt', text: 'kept')
                }
                """, Map.of("seed", "7"));

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
        assertThat(messages(execution))
                .contains(
                        "received generated.txt text/plain false hello hello ",
                        "received generated.pdf application/pdf true %PDF-1.4\n%pp",
                        "Document saved: generated.txt")
                .anyMatch(message -> message.startsWith("received generated.png image/png"))
                .anyMatch(message -> message.startsWith("received generated.jpeg image/jpeg"));
    }

    @Test
    void impossibleFilesAreRefused() throws InterruptedException {
        assertThat(messages(run("flow(type: 'kind') { file('docx') }", Map.of())))
                .contains("IllegalArgumentException: Unknown kind of file 'docx', use png, jpeg, txt or pdf");
        assertThat(messages(run("flow(type: 'side') { file('png', width: 0) }", Map.of())))
                .contains("IllegalArgumentException: width must be between 1 and 4000");
    }

    @Test
    void pollRepeatsUntilTheConditionIsMet() throws InterruptedException {
        FlowExecution execution = run("""
                flow(type: 'polling') {
                    step('wait') {
                        def ready = poll(attempts: 4, every: '10ms') { api(GET, '/ready').body.calls > 2 ? 'ready' : null }
                        info "it is ${ready}"
                    }
                }
                """, Map.of());

        assertThat(messages(execution)).contains("Attempt 1 of 4: not there yet", "it is ready");
        assertThat(targetApi.calls).isEqualTo(3);
    }

    @Test
    void failedStepStopsTheFlow() throws InterruptedException {
        FlowExecution execution = run("""
                flow(type: 'failing') {
                    step('first') { check false, 'no stock' }
                    step('second') { info 'reached' }
                }
                """, Map.of());

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.FAILED);
        assertThat(messages(execution))
                .contains("AssertionError: Step 'first' failed: no stock")
                .doesNotContain("reached");
    }

    @Test
    void stepCanLetTheFlowContinueAfterItsFailure() throws InterruptedException {
        FlowExecution execution = run("""
                flow(type: 'tolerant') {
                    step('first', continueOnFailure: true) { api GET, '/missing' }
                    step('second') { info 'reached' }
                }
                """, Map.of());

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
        assertThat(messages(execution)).contains("Step 'first' failed, continuing: GET /missing returned 404", "reached");
    }

    @Test
    void waitingScriptStopsAtTheTimeLimit() throws InterruptedException {
        FlowExecution execution = run("""
                flow(type: 'slow') {
                    step('wait', continueOnFailure: true) { pause '1m' }
                    step('next') { info 'reached' }
                }
                """, Map.of());

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.FAILED);
        assertThat(messages(execution))
                .contains("Flow stopped after exceeding the time limit of 1500 ms")
                .doesNotContain("reached");
    }

    @Test
    void scriptRunsAnotherFlowAndSwitchesDimension() throws InterruptedException {
        FlowExecution execution = run("""
                flow(type: 'traveller') {
                    step('other') { runFlow 'bundled-greeting', name: 'Bob' }
                    step('move') {
                        switchTo 'application', 'backoffice'
                        info "version ${attribute('version')} at ${path}"
                    }
                }
                """, Map.of());

        assertThat(messages(execution))
                .contains("Hello Bob from dev.customer.web", "version 9 at dev.backoffice");
    }

    @Test
    void parametersHaveDefaultsAndMayBeRequired() throws InterruptedException {
        String script = """
                flow(type: 'parameters', params: [
                        amount: [description: 'How much', required: true],
                        currency: [description: 'Which currency', defaultValue: 'EUR']]) {
                    info "${params.amount} ${params.currency}"
                }
                """;

        assertThat(messages(run(script, Map.of("amount", "12")))).contains("12 EUR");
        assertThat(messages(run(script, Map.of())))
                .contains("IllegalArgumentException: Missing parameter 'amount'");
        assertThat(scriptCompiler.compile(script).getSupportedParameters())
                .containsEntry("amount", "How much");
    }

    @Test
    void misspeltOptionIsReported() throws InterruptedException {
        FlowExecution execution = run("""
                flow(type: 'misspelt') { api GET, '/ready', expects: [200] }
                """, Map.of());

        assertThat(messages(execution)).anySatisfy(message ->
                assertThat(message).contains("Unknown options [expects] of 'api'"));
    }

    @Test
    void everyErrorOfTheArgumentsIsReported() {
        assertThatThrownBy(() -> scriptCompiler.compile("flow(type: 'Not Valid', supports: '(', colour: 'red') { }"))
                .isInstanceOf(InvalidScriptException.class)
                .hasMessageContaining("Unknown flow argument 'colour'")
                .hasMessageContaining("The flow argument 'type' must be lower-case words separated by dashes")
                .hasMessageContaining("The flow argument 'supports' is not a valid pattern: ");
    }

    @Test
    void scriptsThatAreNotFlowsAreRejected() {
        assertThatThrownBy(() -> scriptCompiler.compile(" ")).hasMessage("The script is empty");
        assertThatThrownBy(() -> scriptCompiler.compile("def a = 1"))
                .hasMessage("A script must call flow(...) { }");
        assertThatThrownBy(() -> scriptCompiler.compile("flow(type: 'a') { }\nflow(type: 'b') { }"))
                .hasMessage("A script must call flow(...) { } only once");
        assertThatThrownBy(() -> scriptCompiler.compile("flow(type: 'a') {"))
                .isInstanceOf(InvalidScriptException.class)
                .hasMessageStartingWith("Invalid script: ");
    }

    private FlowExecution run(String script, Map<String, String> parameters) throws InterruptedException {
        FlowExecution execution = flowExecutor.start(scriptCompiler.compile(script), path, parameters);
        assertThat(execution.await(Duration.ofSeconds(20))).isTrue();
        return execution;
    }

    private static List<String> messages(FlowExecution execution) {
        return execution.getLogger().snapshot().stream().map(LogEntry::getData).toList();
    }

    @TestConfiguration
    static class TargetConfiguration {

        @Bean
        TargetApi targetApi() {
            return new TargetApi();
        }
    }

    @RestController
    static class TargetApi {

        private volatile int calls;

        @PostMapping("/orders")
        Map<String, Object> create(@RequestHeader("X-Shop") String shop, @RequestBody Map<String, String> order) {
            return Map.of("id", 7, "item", order.get("item") + "@" + shop);
        }

        @GetMapping("/orders")
        Map<String, Object> read(@RequestParam int id) {
            return Map.of("id", id);
        }

        @GetMapping("/ready")
        Map<String, Object> ready() {
            calls++;
            return Map.of("calls", calls);
        }

        @GetMapping("/items")
        Map<String, Object> items(@RequestParam(defaultValue = "0") int page, @RequestParam int size) {
            return Map.of("content", IntStream.range(page * size, Math.min(5, (page + 1) * size))
                    .mapToObj(id -> Map.of("id", id))
                    .toList());
        }

        @PostMapping("/upload")
        Map<String, Object> upload(@RequestParam MultipartFile document) throws IOException {
            String content = new String(document.getBytes(), StandardCharsets.ISO_8859_1);
            return Map.of(
                    "name", document.getOriginalFilename(),
                    "type", document.getContentType(),
                    "size", document.getSize(),
                    "start", content.substring(0, Math.min(12, content.length())));
        }
    }
}
