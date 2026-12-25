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

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import dev.flowrunner.execution.Credentials;
import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.DimensionPathResolver;
import dev.flowrunner.execution.ExecutionContext;
import dev.flowrunner.execution.ExecutionState;
import dev.flowrunner.execution.ExecutionStateStore;
import dev.flowrunner.execution.FlowAuthenticator;
import dev.flowrunner.execution.FlowExecutionRegistry;
import dev.flowrunner.execution.FlowStatus;
import dev.flowrunner.execution.SessionManager;
import dev.flowrunner.handlers.FlowRunnerHandler;
import dev.flowrunner.http.FlowRequestFactory;
import dev.flowrunner.http.RequestCustomizer;
import dev.flowrunner.logger.FlowExecutionLogger;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Covers {@link FlowExecutorController} over HTTP, with flows calling a small target API served by this test:
 * <ul>
 *   <li>a flow's requests carry the login, cookies and customized headers of its session, and are streamed</li>
 *   <li>logins are shared between flows, and separate for each user</li>
 *   <li>single requests, with and without login, and replayed requests</li>
 *   <li>switching user, cancelling, and the errors of invalid calls</li>
 * </ul>
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.config.location=classpath:/flow-test-execution.yaml")
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class FlowExecutorControllerTests {

    private final DimensionPathResolver pathResolver;
    private final ExecutionStateStore stateStore;
    private final FlowExecutionRegistry executionRegistry;
    private final TestAuthenticator authenticator;
    private final JsonMapper jsonMapper;

    @LocalServerPort
    private int port;

    @BeforeEach
    void targetThisApplication() {
        DimensionPath path = pathResolver.resolve(Map.of("application", "customer"));
        path.instances().getFirst().getMetadata().put("base-uri", "http://localhost:" + port);
        stateStore.clear();
        authenticator.logins = 0;
    }

    @Test
    void flowSendsRequestsInTheSessionOfItsUser() {
        Response response = post("/flow/executor/handle?type=whoami&environment=dev&application=customer&channel=", "{}");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.contentType()).startsWith("text/event-stream");
        assertThat(response.asString())
                .contains("user=carol, visits=2, trace=dev.customer.web")
                .contains("Execution completed successfully.")
                .contains("curl -X GET");
        String executionId = response.header(FlowExecutorController.EXECUTION_ID);
        assertThat(executionRegistry.find(executionId).orElseThrow().getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
    }

    @Test
    void loginIsSharedBetweenFlows() {
        post("/flow/executor/handle?type=whoami&application=customer", "{}");
        post("/flow/executor/handle?type=whoami&application=customer", "{}");

        assertThat(authenticator.logins).isEqualTo(1);
    }

    @Test
    void switchingUserChangesTheLogin() {
        int status = given().port(port)
                .formParam("username", "dave").formParam("password", "secret-of-dave")
                .queryParam("application", "backoffice")
                .post("/flow/executor/update-configuration")
                .statusCode();

        assertThat(status).isEqualTo(204);
        assertThat(post("/flow/executor/handle?type=whoami&application=backoffice", "{}").asString())
                .contains("user=dave");
    }

    @Test
    void flowSwitchesPathAndUser() {
        String log = post("/flow/executor/handle?type=traveller&application=customer", "{}").asString();

        assertThat(log)
                .contains("at dev.backoffice")
                .contains("back at dev.customer.web as erin")
                .contains("Execution completed successfully.");
    }

    @Test
    void singleRequestIsSentAsTheUserOnlyWhenAsked() {
        assertThat(post("/flow/executor/handle-api?application=customer&path=/target/me&method=GET&authenticated=true", "{}")
                .asString()).contains("carol");
        assertThat(post("/flow/executor/handle-api?application=customer&path=/target/me&method=GET", "{}")
                .asString()).contains("returned 400").contains("Execution completed with errors.");
    }

    @Test
    void singleRequestSendsItsBody() {
        assertThat(post("/flow/executor/handle-api?application=customer&path=/target/echo&method=POST", "{\"amount\": 12}")
                .asString()).contains("echo 12");
    }

    @Test
    void loggedRequestCanBeReplayed() {
        String log = post("/flow/executor/handle?type=whoami&application=customer", "{}").asString();
        Matcher hash = Pattern.compile("\"curlHash\":\"([^\"]+)\"").matcher(log);
        assertThat(hash.find()).isTrue();

        assertThat(post("/flow/executor/handle-curl?curlHash=" + hash.group(1), "{}").asString())
                .contains("carol")
                .contains("Execution completed successfully.");
        assertThat(authenticator.logins).isEqualTo(1);
    }

    @Test
    void invalidCallsExplainThemselves() {
        assertProblem(post("/flow/executor/handle?type=missing&application=customer", "{}"), 404, "Unknown flow 'missing'");
        assertProblem(post("/flow/executor/handle?type=whoami&application=nope", "{}"),
                400, "Unknown value 'nope' for dimension 'application'");
        assertProblem(post("/flow/executor/handle-curl?curlHash=nope", "{}"),
                404, "Request 'nope' can't be replayed any more");
        assertProblem(post("/flow/executor/cancel?executionId=nope", "{}"), 404, "Unknown execution 'nope'");
    }

    @Test
    void finishedExecutionCanStillBeCancelledWithoutEffect() {
        String id = post("/flow/executor/handle?type=whoami&application=customer", "{}")
                .header(FlowExecutorController.EXECUTION_ID);

        assertThat(post("/flow/executor/cancel?executionId=" + id, "{}").statusCode()).isEqualTo(204);
        assertThat(executionRegistry.find(id).orElseThrow().getStatus()).isEqualTo(FlowStatus.SUCCEEDED);
    }

    private void assertProblem(Response response, int status, String detail) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(jsonMapper.readTree(response.asString()).path("detail").asString()).isEqualTo(detail);
    }

    private Response post(String path, String body) {
        Response response = given().port(port)
                .contentType("application/json")
                .accept("text/event-stream")
                .body(body)
                .post(path);
        // A stream only ends with its flow, so reading it all waits for the flow
        response.asString();
        return response;
    }

    @TestConfiguration
    static class TargetConfiguration {

        @Bean
        TestAuthenticator testAuthenticator() {
            return new TestAuthenticator();
        }

        @Bean
        TargetApi targetApi() {
            return new TargetApi();
        }

        @Bean
        RequestCustomizer traceCustomizer() {
            return (ExecutionState state, RequestSpecification specification) ->
                    specification.header("X-Trace", state.getPath().path());
        }

        @Bean
        WhoamiHandler whoamiHandler(FlowRequestFactory requestFactory) {
            return new WhoamiHandler(requestFactory);
        }

        @Bean
        TravellerHandler travellerHandler(SessionManager sessionManager) {
            return new TravellerHandler(sessionManager);
        }
    }

    static class TestAuthenticator implements FlowAuthenticator {

        private volatile int logins;

        @Override
        public boolean supports(DimensionPath path) {
            return true;
        }

        @Override
        public void authenticate(ExecutionState state) {
            logins++;
            state.setAccessToken(state.getCredentials().username());
        }
    }

    @RestController
    static class TargetApi {

        @GetMapping("/target/me")
        ResponseEntity<Map<String, Object>> me(
                @RequestHeader("Authorization") String authorization,
                @RequestHeader("X-Trace") String trace,
                @CookieValue(name = "visits", defaultValue = "0") int visits) {
            return ResponseEntity.ok()
                    .header("Set-Cookie", "visits=" + (visits + 1) + "; Path=/")
                    .body(Map.of("user", authorization.replace("Bearer ", ""), "visits", visits + 1, "trace", trace));
        }

        @PostMapping("/target/echo")
        Map<String, Object> echo(@RequestBody Map<String, Object> body) {
            return Map.of("answer", "echo " + body.get("amount"));
        }
    }

    record Me(String user, int visits, String trace) {
    }

    @RequiredArgsConstructor
    static class WhoamiHandler implements FlowRunnerHandler {

        private final FlowRequestFactory requestFactory;

        @Override
        public void run(Map<String, String> parameters) {
            requestFactory.request().path("/target/me").build().get();
            Me me = requestFactory.request().path("/target/me").build().getAs(Me.class);
            FlowExecutionLogger.info("user=%s, visits=%d, trace=%s".formatted(me.user(), me.visits(), me.trace()));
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

    @RequiredArgsConstructor
    static class TravellerHandler implements FlowRunnerHandler {

        private final SessionManager sessionManager;

        @Override
        public void run(Map<String, String> parameters) {
            sessionManager.switchTo("application", "backoffice");
            sessionManager.join();
            FlowExecutionLogger.info("at " + ExecutionContext.current().getPath());
            sessionManager.switchTo("application", "customer");
            sessionManager.join(new Credentials("erin", "secret-of-erin"));
            ExecutionState state = ExecutionContext.current().getState();
            FlowExecutionLogger.info("back at %s as %s".formatted(state.getPath(), state.getAccessToken()));
            sessionManager.logout();
        }

        @Override
        public boolean isolated() {
            return true;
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
