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
package dev.flowrunner.sql;

import static org.assertj.core.api.Assertions.assertThat;

import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.DimensionPathResolver;
import dev.flowrunner.execution.FlowExecution;
import dev.flowrunner.execution.FlowExecutor;
import dev.flowrunner.execution.FlowStatus;
import dev.flowrunner.logger.FlowExecutionLogger.LogEntry;
import dev.flowrunner.script.ScriptCompiler;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Covers {@link SqlClient} through a flow script: statements with parameters, their log, and a path without database.
 */
@SpringBootTest(properties = "spring.config.location=classpath:/flow-test-execution.yaml")
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class SqlClientTests {

    private static final String SCRIPT = """
            flow(type: 'database') {
                sqlUpdate 'create table account (id int, owner varchar(20))'
                sqlUpdate 'insert into account values (?, ?)', 1, "al${'ice'}"
                def rows = sql 'select * from account where owner = ?', 'alice'
                check rows.size() == 1, 'one account expected'
                info "account ${rows[0].id}"
            }
            """;

    private final FlowExecutor flowExecutor;
    private final ScriptCompiler scriptCompiler;
    private final DimensionPathResolver pathResolver;

    @Test
    void statementsRunOnTheDatabaseOfThePath() throws InterruptedException {
        DimensionPath path = pathResolver.resolve(Map.of("application", "backoffice"));
        path.instances().getLast().getMetadata().put(SqlClient.URL, "jdbc:h2:mem:accounts;DB_CLOSE_DELAY=-1");

        FlowExecution execution = run(path);

        assertThat(messages(execution))
                .contains("account 1", "1 rows affected", "insert into account values (?, ?)\n-- [1, alice]");
        assertThat(execution.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
    }

    @Test
    void pathWithoutDatabaseIsReported() throws InterruptedException {
        FlowExecution execution = run(pathResolver.resolve(Map.of("application", "customer")));

        assertThat(messages(execution))
                .contains("IllegalStateException: No attribute 'jdbc-url' on 'dev.customer.web'");
    }

    private FlowExecution run(DimensionPath path) throws InterruptedException {
        FlowExecution execution = flowExecutor.start(scriptCompiler.compile(SCRIPT), path, Map.of());
        assertThat(execution.await(Duration.ofSeconds(20))).isTrue();
        return execution;
    }

    private static List<String> messages(FlowExecution execution) {
        return execution.getLogger().snapshot().stream().map(LogEntry::getData).toList();
    }
}
