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

import dev.flowrunner.execution.Credentials;
import dev.flowrunner.execution.ExecutionState;
import io.restassured.http.Cookie;

import java.util.List;
import java.util.Optional;

/**
 * Session kept for later flows. Only names are shown, never the values of its cookies, attributes or token.
 *
 * @param username empty when no user logged in
 */
public record SessionSummary(
        String path,
        String username,
        boolean authenticated,
        boolean accessToken,
        List<String> cookies,
        List<String> attributes) {

    public static SessionSummary of(ExecutionState state) {
        return new SessionSummary(
                state.getPath().path(),
                Optional.ofNullable(state.getCredentials()).map(Credentials::username).orElse(""),
                state.isAuthenticated(),
                state.getAccessToken() != null,
                state.getCookieFilter().getCookies().asList().stream().map(Cookie::getName).sorted().toList(),
                state.getAttributes().keySet().stream().sorted().toList());
    }
}
