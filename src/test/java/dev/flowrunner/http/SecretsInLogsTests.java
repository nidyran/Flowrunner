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
package dev.flowrunner.http;

import static org.assertj.core.api.Assertions.assertThat;

import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.DimensionPathResolver;
import dev.flowrunner.execution.FlowExecution;
import dev.flowrunner.execution.FlowExecutor;
import dev.flowrunner.execution.FlowStatus;
import dev.flowrunner.logger.FlowExecutionLogger.LogEntry;
import dev.flowrunner.logger.FlowExecutionLogger.LogEntryType;
import dev.flowrunner.script.ScriptCompiler;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Covers secrets in the log of real requests: they are sent as they are, but neither the entries, their cURL commands
 * nor later messages show them, whatever name they come back under. A replayed request still sends them.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.config.location=classpath:/flow-test-execution.yaml")
@Import(SecretsInLogsTests.LoginApi.class)
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class SecretsInLogsTests {

    private static final String SCRIPT = """
            flow(type: 'secrets') {
                step('login') {
                    def r = api POST, '/login', body: [user: 'carol', password: "it's-hunter2"], headers: ['X-Api-Key': 'key-hunter2']
                    check r.body.accepted, 'the secrets were not sent as they are'
                    save token: r.body.access_token
                    info "saved ${r.body.access_token}, configured ${attribute('password')}"
                }
            }
            """;

    private final FlowExecutor flowExecutor;
    private final ScriptCompiler scriptCompiler;
    private final DimensionPathResolver pathResolver;
    private final RequestRunner requestRunner;

    @LocalServerPort
    private int port;

    @Test
    void secretsAreSentButNeverLogged() throws InterruptedException {
        DimensionPath path = pathResolver.resolve(Map.of("application", "customer"));
        path.instances().getFirst().getMetadata().put(DimensionPath.BASE_URI, "http://localhost:%d".formatted(port));

        FlowExecution execution = flowExecutor.start(scriptCompiler.compile(SCRIPT), path, Map.of());
        List<LogEntry> entries = entriesOf(execution);

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
        assertThat(entries).extracting(LogEntry::getData).contains("saved ***, configured ***");
        assertNoSecret(entries);

        String replayId = entries.stream()
                .filter(entry -> entry.getKind() == LogEntryType.REQUEST)
                .map(entry -> entry.getMetadata().get("curlHash").toString())
                .findFirst()
                .orElseThrow();
        List<LogEntry> replayed = entriesOf(requestRunner.replay(replayId));

        assertThat(replayed).extracting(LogEntry::getData).anyMatch(data -> data.contains("\"accepted\": true"));
        assertNoSecret(replayed);
    }

    private static List<LogEntry> entriesOf(FlowExecution execution) throws InterruptedException {
        assertThat(execution.await(Duration.ofSeconds(20))).isTrue();
        return execution.getLogger().snapshot();
    }

    private static void assertNoSecret(List<LogEntry> entries) {
        assertThat(entries).allSatisfy(entry -> assertThat("%s %s".formatted(entry.getData(), entry.getMetadata()))
                .doesNotContain("hunter2", "secret-of-carol"));
        assertThat(entries).anySatisfy(entry -> assertThat(entry.getMetadata().get("curl"))
                .asString()
                .contains("curl -X POST", "X-Api-Key: ***", "\"user\":\"carol\""));
    }

    @RestController
    static class LoginApi {

        @PostMapping("/login")
        ResponseEntity<Map<String, Object>> login(
                @RequestHeader("X-Api-Key") String key, @RequestBody Map<String, String> login) {
            boolean accepted = "key-hunter2".equals(key) && "it's-hunter2".equals(login.get("password"));
            return ResponseEntity.ok()
                    .header("Set-Cookie", "session=cookie-hunter2")
                    .body(Map.of("accepted", accepted, "access_token", "token-hunter2", "echo", key));
        }
    }
}
