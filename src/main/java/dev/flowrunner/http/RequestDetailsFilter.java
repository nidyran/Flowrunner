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

import dev.flowrunner.execution.ExecutionState;
import dev.flowrunner.logger.ApplicationRequestLoggingFilter;
import io.restassured.filter.Filter;
import io.restassured.filter.FilterContext;
import io.restassured.response.Response;
import io.restassured.specification.FilterableRequestSpecification;
import io.restassured.specification.FilterableResponseSpecification;
import lombok.RequiredArgsConstructor;

/**
 * Completes the log entry of a request with its path, its cURL command and the identifier to replay it.
 */
@RequiredArgsConstructor
class RequestDetailsFilter implements Filter {

    private final FlowRequest request;
    private final ExecutionState state;
    private final RequestReplayStore replayStore;

    @Override
    public Response filter(
            FilterableRequestSpecification requestSpec, FilterableResponseSpecification responseSpec, FilterContext ctx) {
        ApplicationRequestLoggingFilter.enrichNextLogEntry("application", state.getPath().path());
        ApplicationRequestLoggingFilter.enrichNextLogEntry("curl", CurlCommand.of(requestSpec));
        ApplicationRequestLoggingFilter.enrichNextLogEntry("curlHash", replayStore.add(request, state));
        return ctx.next(requestSpec, responseSpec);
    }
}
