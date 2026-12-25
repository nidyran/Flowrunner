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

import dev.flowrunner.trace.OtlpReader;
import dev.flowrunner.trace.TraceSpan;
import dev.flowrunner.trace.TraceStore;
import dev.flowrunner.trace.TraceSummary;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Receives the spans of the tested services, at the address OpenTelemetry agents expect, and returns them by trace.
 */
@RestController
@RequiredArgsConstructor
public class TraceController {

    private static final String PROTOBUF = "application/x-protobuf";

    private final OtlpReader otlpReader;
    private final TraceStore traceStore;

    @PostMapping(value = "/v1/traces", consumes = PROTOBUF)
    public ResponseEntity<Void> receive(
            @RequestBody byte[] export,
            @RequestHeader(name = HttpHeaders.CONTENT_ENCODING, defaultValue = "identity") String encoding) {
        traceStore.add(otlpReader.read(export, encoding));
        return ResponseEntity.ok().build();
    }

    @GetMapping("/api/traces")
    public List<TraceSummary> list() {
        return traceStore.findAll();
    }

    @GetMapping("/api/traces/{traceId}")
    public List<TraceSpan> get(@PathVariable String traceId) {
        return traceStore.find(traceId);
    }
}
