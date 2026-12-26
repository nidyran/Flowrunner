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
package dev.flowrunner.execution;

import static org.assertj.core.api.Assertions.assertThat;

import dev.flowrunner.handlers.FlowRunnerHandler;
import dev.flowrunner.http.FlowRequestFactory;
import dev.flowrunner.logger.FlowExecutionLogger;
import dev.flowrunner.logger.FlowExecutionLogger.LogEntry;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Covers the logins flows share, against a target API served by this test whose tokens can be revoked:
 * <ul>
 *   <li>a login that is no longer accepted is renewed once, for the flow and for later ones</li>
 *   <li>flows starting together, and flows whose login expires together, log in once</li>
 *   <li>a flow with its own session renews its own login, and leaves the shared one alone</li>
 *   <li>what a flow kept in its session survives a renewal</li>
 *   <li>a blank session logs in for itself, although a shared login exists</li>
 *   <li>a 401 the flow expects, one without a login, one to a login of the request itself, and one that stays after
 *   a renewal</li>
 * </ul>
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.config.location=classpath:/flow-test-shared-login.yaml")
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class SharedLoginTests {

    private static final Duration LONG_ENOUGH = Duration.ofSeconds(20);

    private final FlowExecutor flowExecutor;
    private final FlowRequestFactory requestFactory;
    private final SessionManager sessionManager;
    private final DimensionPathResolver pathResolver;
    private final ExecutionStateStore stateStore;
    private final TokenAuthenticator authenticator;

    @LocalServerPort
    private int port;

    @BeforeEach
    void targetThisApplication() {
        path().instances().getFirst().getMetadata().put("base-uri", "http://localhost:" + port);
        stateStore.clear();
        authenticator.logins.set(0);
        authenticator.accepted.clear();
    }

    @Test
    void refusedLoginIsRenewedForTheFlowAndForLaterOnes() throws InterruptedException {
        FlowExecution execution = run(SessionMode.SHARED, () -> {
            callProfile();
            authenticator.accepted.clear();
            callProfile();
        });
        FlowExecution later = run(SessionMode.SHARED, this::callProfile);

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
        assertThat(messages(execution)).contains("The login on 'dev' is no longer accepted, renewing it");
        assertThat(later.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
        assertThat(authenticator.logins).hasValue(2);
    }

    @Test
    void flowsStartingTogetherLogInOnce() throws InterruptedException {
        assertThat(runTogether(6)).containsOnly(FlowStatus.SUCCEEDED);

        assertThat(authenticator.logins).hasValue(1);
    }

    @Test
    void flowsWhoseLoginExpiresTogetherRenewItOnce() throws InterruptedException {
        run(SessionMode.SHARED, this::callProfile);
        authenticator.accepted.clear();

        assertThat(runTogether(6)).containsOnly(FlowStatus.SUCCEEDED);

        assertThat(authenticator.logins).hasValue(2);
    }

    @Test
    void isolatedFlowRenewsItsOwnLogin() throws InterruptedException {
        run(SessionMode.SHARED, this::callProfile);
        String shared = sharedToken();

        FlowExecution execution = run(SessionMode.ISOLATED, () -> {
            authenticator.accepted.remove(ExecutionContext.current().getState().getAccessToken());
            callProfile();
        });

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
        assertThat(authenticator.logins).hasValue(3);
        assertThat(sharedToken()).isEqualTo(shared);
    }

    @Test
    void renewalKeepsWhatTheFlowStored() throws InterruptedException {
        FlowExecution execution = run(SessionMode.SHARED, () -> {
            ExecutionContext.current().getState().setAttribute("order", "42");
            authenticator.accepted.clear();
            callProfile();
            FlowExecutionLogger.info("order " + ExecutionContext.current().getState()
                    .getAttribute("order", String.class).orElse("lost"));
        });

        assertThat(messages(execution)).contains("order 42");
    }

    @Test
    void blankSessionLogsInForItself() throws InterruptedException {
        run(SessionMode.SHARED, this::callProfile);

        FlowExecution execution = run(SessionMode.SHARED, () -> {
            sessionManager.incognito();
            sessionManager.join();
            callProfile();
        });

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
        assertThat(authenticator.logins).hasValue(2);
    }

    @Test
    void expectedRefusalIsNotRenewed() throws InterruptedException {
        FlowExecution execution = run(SessionMode.SHARED, () -> {
            authenticator.accepted.clear();
            requestFactory.request().path("/target/profile").expectedStatus(401).build().get();
        });

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
        assertThat(authenticator.logins).hasValue(1);
    }

    @Test
    void requestWithoutLoginStaysRefused() throws InterruptedException {
        FlowExecution execution = run(SessionMode.SHARED, () -> {
            sessionManager.incognito();
            callProfile();
        });

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.FAILED);
        assertThat(messages(execution)).contains("AssertionError: GET /target/profile returned 401");
        assertThat(authenticator.logins).hasValue(1);
    }

    @Test
    void requestWithItsOwnLoginStaysRefused() throws InterruptedException {
        FlowExecution execution = run(SessionMode.SHARED, () -> requestFactory.request()
                .path("/target/profile").header("Authorization", "Bearer someone-else").build().get());

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.FAILED);
        assertThat(authenticator.logins).hasValue(1);
    }

    @Test
    void refusalThatStaysAfterARenewalFailsTheFlow() throws InterruptedException {
        FlowExecution execution = run(SessionMode.SHARED,
                () -> requestFactory.request().path("/target/forbidden").build().get());

        assertThat(execution.getStatus()).isEqualTo(FlowStatus.FAILED);
        assertThat(messages(execution)).contains("AssertionError: GET /target/forbidden returned 401");
        assertThat(authenticator.logins).hasValue(2);
    }

    private void callProfile() {
        requestFactory.request().path("/target/profile").build().get();
    }

    private String sharedToken() {
        return stateStore.findAll().getFirst().getAccessToken();
    }

    private DimensionPath path() {
        return pathResolver.resolve(Map.of());
    }

    private FlowExecution run(SessionMode mode, Runnable body) throws InterruptedException {
        FlowExecution execution = flowExecutor.start(new LoginFlow(mode, body), path(), Map.of());
        assertThat(execution.await(LONG_ENOUGH)).isTrue();
        return execution;
    }

    private List<FlowStatus> runTogether(int count) throws InterruptedException {
        List<FlowExecution> executions = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            executions.add(flowExecutor.start(new LoginFlow(SessionMode.SHARED, this::callProfile), path(), Map.of()));
        }
        for (FlowExecution execution : executions) {
            assertThat(execution.await(LONG_ENOUGH)).isTrue();
        }
        return executions.stream().map(FlowExecution::getStatus).toList();
    }

    private static List<String> messages(FlowExecution execution) {
        return execution.getLogger().snapshot().stream()
                .map(LogEntry::getData)
                .filter(Objects::nonNull)
                .toList();
    }

    @TestConfiguration
    static class TargetConfiguration {

        @Bean
        TokenAuthenticator tokenAuthenticator() {
            return new TokenAuthenticator();
        }

        @Bean
        TargetApi targetApi(TokenAuthenticator authenticator) {
            return new TargetApi(authenticator);
        }
    }

    static class TokenAuthenticator implements FlowAuthenticator {

        private final AtomicInteger logins = new AtomicInteger();
        private final Set<String> accepted = ConcurrentHashMap.newKeySet();

        @Override
        public boolean supports(DimensionPath path) {
            return true;
        }

        @Override
        public void authenticate(ExecutionState state) {
            String token = "token-number-" + logins.incrementAndGet();
            pause();
            accepted.add(token);
            state.setAccessToken(token);
        }

        /**
         * Long enough for the other flows to need the login while it is being made.
         */
        private static void pause() {
            try {
                Thread.sleep(Duration.ofMillis(200));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }

    @RestController
    @RequiredArgsConstructor
    static class TargetApi {

        private final TokenAuthenticator authenticator;

        @GetMapping("/target/profile")
        ResponseEntity<Map<String, Object>> profile(
                @RequestHeader(name = "Authorization", defaultValue = "") String authorization) {
            if (authenticator.accepted.contains(authorization.replace("Bearer ", ""))) {
                return ResponseEntity.ok(Map.of("user", "alice"));
            }
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        @GetMapping("/target/forbidden")
        ResponseEntity<Void> forbidden() {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
    }

    @RequiredArgsConstructor
    static class LoginFlow implements FlowRunnerHandler {

        private final SessionMode mode;
        private final Runnable body;

        @Override
        public void run(Map<String, String> parameters) {
            body.run();
        }

        @Override
        public boolean isolated() {
            return mode == SessionMode.ISOLATED;
        }

        @Override
        public String supportedDimensionsPattern() {
            return ".*";
        }

        @Override
        public String module() {
            return "test";
        }
    }
}
