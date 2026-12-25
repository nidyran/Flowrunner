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

import dev.flowrunner.execution.Credentials;
import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.DimensionPathResolver;
import dev.flowrunner.execution.ExecutionState;
import dev.flowrunner.execution.ExecutionStateStore;
import dev.flowrunner.mcp.FlowTools;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

/**
 * Covers {@link SessionController}: kept sessions are listed by path and user without any secret, and can be forgotten,
 * by the API and by agents.
 */
@SpringBootTest(properties = "spring.config.location=classpath:/flow-test-execution.yaml")
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class SessionControllerTests {

    private final SessionController sessionController;
    private final FlowTools flowTools;
    private final ExecutionStateStore stateStore;
    private final DimensionPathResolver pathResolver;
    private final JsonMapper jsonMapper;

    @BeforeEach
    void forgetSessions() {
        stateStore.clear();
    }

    @Test
    void sessionsAreListedWithoutTheirSecrets() {
        DimensionPath path = pathResolver.resolve(Map.of("application", "customer"));
        stateStore.save(new ExecutionState(path, null));
        ExecutionState state = new ExecutionState(path, new Credentials("carol", "hunter2-password"));
        state.setAccessToken("hunter2-token");
        state.setAuthenticated(true);
        state.setAttribute("cart", "hunter2-cart");
        stateStore.save(state);

        List<SessionSummary> sessions = sessionController.list();

        assertThat(sessions).containsExactly(
                new SessionSummary("dev.customer.web", "", false, false, List.of(), List.of()),
                new SessionSummary("dev.customer.web", "carol", true, true, List.of(), List.of("cart")));
        assertThat(jsonMapper.writeValueAsString(sessions)).doesNotContain("hunter2");
        assertThat(flowTools.listSessions()).isEqualTo(sessions);
    }

    @Test
    void sessionsAreForgotten() {
        DimensionPath path = pathResolver.resolve(Map.of("application", "customer"));
        stateStore.save(new ExecutionState(path, null));
        sessionController.clear();
        assertThat(sessionController.list()).isEmpty();

        stateStore.save(new ExecutionState(path, null));
        flowTools.clearSessions();
        assertThat(flowTools.listSessions()).isEmpty();
    }
}
