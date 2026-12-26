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
package example.login;

import dev.flowrunner.execution.Credentials;
import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.ExecutionState;
import dev.flowrunner.execution.FlowAuthenticator;
import dev.flowrunner.http.FlowRequestFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Logs in to Keycloak on the paths that have the attributes {@code openid} and {@code client}.
 */
@Component
@RequiredArgsConstructor
public class KeycloakAuthenticator implements FlowAuthenticator {

    private final FlowRequestFactory requestFactory;

    @Override
    public boolean supports(DimensionPath path) {
        return path.attribute("openid").isPresent() && path.attribute("client").isPresent();
    }

    @Override
    public void authenticate(ExecutionState state) {
        DimensionPath path = state.getPath();
        Credentials credentials = state.getCredentials();
        String token = requestFactory.request()
                .path(path.attribute("openid").orElseThrow() + "/token")
                .formParam("grant_type", "password")
                .formParam("scope", "openid")
                .formParam("client_id", path.attribute("client").orElseThrow())
                .formParam("username", credentials.username())
                .formParam("password", credentials.password())
                .build()
                .postForJson()
                .path("access_token")
                .asString();
        state.setAccessToken(token);
    }
}
