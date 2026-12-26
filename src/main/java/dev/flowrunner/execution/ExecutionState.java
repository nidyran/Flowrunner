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

import dev.flowrunner.logger.FlowExecutionLogger;
import io.restassured.filter.cookie.CookieFilter;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Session of one user on one dimension path: cookies, access token and any attribute a flow wants to keep.
 */
@Getter
public class ExecutionState {

    private final DimensionPath path;
    private final Credentials credentials;
    private final Map<String, Object> attributes = new ConcurrentHashMap<>();
    private CookieFilter cookieFilter = new CookieFilter();
    private String accessToken;
    @Setter
    private boolean authenticated;
    /**
     * Identifies the login of the session, or the one it had before leaving it. Flows sharing a login have it in common.
     */
    @Setter(AccessLevel.PACKAGE)
    private String loginId;

    public ExecutionState(DimensionPath path, Credentials credentials) {
        this.path = path;
        this.credentials = credentials;
    }

    public ExecutionState duplicate() {
        ExecutionState copy = withCredentials(credentials);
        copy.takeLoginOf(this);
        return copy;
    }

    /**
     * Continues with the login of another session of the same user. Attributes only this session has are kept.
     */
    void takeLoginOf(ExecutionState other) {
        cookieFilter = new CookieFilter();
        other.cookieFilter.getCookies().asList().forEach(cookieFilter::addCookie);
        attributes.putAll(other.attributes);
        accessToken = other.accessToken;
        authenticated = other.authenticated;
        loginId = other.loginId;
    }

    /**
     * Drops the cookies and the access token. Keeps the attributes, which may be results of the flow.
     */
    void forgetLogin() {
        cookieFilter = new CookieFilter();
        accessToken = null;
        authenticated = false;
    }

    void completeLogin() {
        authenticated = true;
        loginId = UUID.randomUUID().toString();
    }

    /**
     * A blank session of the same user on the same path.
     */
    public ExecutionState fresh() {
        return withCredentials(credentials);
    }

    /**
     * A blank session of another user on the same path.
     */
    public ExecutionState withCredentials(Credentials newCredentials) {
        return new ExecutionState(path, newCredentials);
    }

    public void setAccessToken(String newAccessToken) {
        accessToken = newAccessToken;
        FlowExecutionLogger.getLogger().hide(newAccessToken);
    }

    public <T> Optional<T> getAttribute(String name, Class<T> type) {
        return Optional.ofNullable(attributes.get(name)).map(type::cast);
    }

    public void setAttribute(String name, Object value) {
        attributes.put(name, value);
        FlowExecutionLogger.getLogger().hideSensitive(Map.of(name, value));
    }
}
