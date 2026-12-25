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

import com.zaxxer.hikari.HikariDataSource;
import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.ExecutionContext;
import dev.flowrunner.logger.FlowExecutionLogger;
import jakarta.annotation.PreDestroy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Runs SQL on the database of the current dimension path, given by its attributes {@code jdbc-url},
 * {@code jdbc-username} and {@code jdbc-password}. Values belong in parameters, never in the statement.
 */
@Component
public class SqlClient {

    public static final String URL = "jdbc-url";
    public static final String USERNAME = "jdbc-username";
    public static final String PASSWORD = "jdbc-password";

    private static final int TIMEOUT_SECONDS = 30;
    private static final int MAX_ROWS = 1000;
    private static final int MAX_CONNECTIONS = 5;
    private static final long IDLE_MILLIS = 60_000;
    private static final long CONNECTION_MILLIS = 10_000;

    private final Map<Database, HikariDataSource> pools = new ConcurrentHashMap<>();

    @PreDestroy
    void close() {
        pools.values().forEach(HikariDataSource::close);
    }

    /**
     * Runs a query and returns its first thousand rows, whose column names are case-insensitive.
     */
    public List<Map<String, Object>> query(String statement, Object... parameters) {
        List<Map<String, Object>> rows =
                run(statement, parameters, template -> template.queryForList(statement, parameters));
        FlowExecutionLogger.info("%d rows".formatted(rows.size()));
        return rows;
    }

    /**
     * Runs a statement that changes data and returns how many rows it affected.
     */
    public int update(String statement, Object... parameters) {
        int rows = run(statement, parameters, template -> template.update(statement, parameters));
        FlowExecutionLogger.info("%d rows affected".formatted(rows));
        return rows;
    }

    private <T> T run(String statement, Object[] parameters, Function<JdbcTemplate, T> work) {
        DimensionPath path = ExecutionContext.current().getPath();
        String url = path.attribute(URL).orElseThrow(() -> new IllegalStateException(
                "No attribute '%s' on '%s'".formatted(URL, path)));
        logStatement(statement, parameters);
        Database database = new Database(
                url, path.attribute(USERNAME).orElse(null), path.attribute(PASSWORD).orElse(null));
        JdbcTemplate template = new JdbcTemplate(pools.computeIfAbsent(database, SqlClient::connect));
        template.setQueryTimeout(TIMEOUT_SECONDS);
        template.setMaxRows(MAX_ROWS);
        return work.apply(template);
    }

    private static HikariDataSource connect(Database database) {
        HikariDataSource pool = new HikariDataSource();
        pool.setJdbcUrl(database.url());
        pool.setUsername(database.username());
        pool.setPassword(database.password());
        pool.setMaximumPoolSize(MAX_CONNECTIONS);
        // Flows run now and then: no connection is kept in between
        pool.setMinimumIdle(0);
        pool.setIdleTimeout(IDLE_MILLIS);
        pool.setConnectionTimeout(CONNECTION_MILLIS);
        return pool;
    }

    private void logStatement(String statement, Object[] parameters) {
        String log = statement.strip();
        if (parameters.length > 0) {
            log = "%s\n-- %s".formatted(log, Arrays.toString(parameters));
        }
        FlowExecutionLogger.sql(log);
    }

    private record Database(String url, String username, String password) {
    }
}
