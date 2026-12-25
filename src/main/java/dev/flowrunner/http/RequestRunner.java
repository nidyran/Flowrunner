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

import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.ExecutionContext;
import dev.flowrunner.execution.FlowExecution;
import dev.flowrunner.execution.FlowExecutor;
import dev.flowrunner.execution.SessionManager;
import dev.flowrunner.execution.SessionMode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Sends single requests outside any flow: those written in the API tester, and those replayed from a log.
 */
@Component
@RequiredArgsConstructor
public class RequestRunner {

    private final FlowExecutor flowExecutor;
    private final SessionManager sessionManager;
    private final FlowRequestFactory requestFactory;
    private final RequestReplayStore replayStore;

    public FlowExecution start(DimensionPath dimensionPath, String method, String path, boolean authenticated, Object payload) {
        return flowExecutor.launch("api-call", dimensionPath, execution -> {
            if (authenticated) {
                sessionManager.open(dimensionPath, Map.of(), SessionMode.SHARED);
                sessionManager.join();
            } else {
                sessionManager.open(dimensionPath, Map.of(), SessionMode.INCOGNITO);
            }
            requestFactory.request().method(method).path(path).payload(payload).build().execute();
        });
    }

    /**
     * Sends a logged request again, in the session it was first sent in.
     */
    public FlowExecution replay(String id) {
        RequestReplayStore.SentRequest sent = replayStore.find(id)
                .orElseThrow(() -> new NoSuchElementException("Request '%s' can't be replayed any more".formatted(id)));
        DimensionPath path = sent.state().getPath();
        return flowExecutor.launch("replay", path, execution -> {
            sessionManager.open(path, Map.of(), SessionMode.INCOGNITO);
            ExecutionContext.current().setState(sent.state().duplicate());
            sent.request().execute();
        });
    }
}
