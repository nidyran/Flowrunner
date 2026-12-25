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
package dev.flowrunner.script;

import dev.flowrunner.execution.SessionManager;
import dev.flowrunner.handlers.FlowRunnerRegistry;
import dev.flowrunner.http.FlowRequestFactory;
import dev.flowrunner.sql.SqlClient;
import dev.flowrunner.storage.AssetStore;
import dev.flowrunner.storage.DocumentStore;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * What the verbs of a flow script are built on.
 */
@Component
public record ScriptTools(
        FlowRequestFactory requestFactory,
        SessionManager sessionManager,
        FlowRunnerRegistry flowRegistry,
        DocumentStore documentStore,
        AssetStore assetStore,
        SqlClient sqlClient,
        JsonMapper jsonMapper,
        ApplicationContext applicationContext) {
}
