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
package dev.flowrunner.trace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.protobuf.ByteString;
import dev.flowrunner.api.TraceController;
import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.DimensionPathResolver;
import dev.flowrunner.execution.FlowExecution;
import dev.flowrunner.execution.FlowExecutor;
import dev.flowrunner.mcp.FlowTools;
import dev.flowrunner.script.ScriptCompiler;
import io.opentelemetry.proto.collector.trace.v1.ExportTraceServiceRequest;
import io.opentelemetry.proto.common.v1.AnyValue;
import io.opentelemetry.proto.common.v1.KeyValue;
import io.opentelemetry.proto.resource.v1.Resource;
import io.opentelemetry.proto.trace.v1.ResourceSpans;
import io.opentelemetry.proto.trace.v1.ScopeSpans;
import io.opentelemetry.proto.trace.v1.Span;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Covers the traces: a request on a traced path starts one, the spans that a service exports over HTTP join it, those
 * of unrelated traces are ignored, untraced paths start none, and unreadable exports are refused.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.config.location=classpath:/flow-test-execution.yaml")
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class TraceTests {

    private static final String SCRIPT = "flow(type: 'traced') { api GET, '/api/flowrunner/handlers' }";
    private static final String UNRELATED = "0af7651916cd43dd8448eb211c80319c";

    private final FlowTools flowTools;
    private final FlowExecutor flowExecutor;
    private final ScriptCompiler scriptCompiler;
    private final DimensionPathResolver pathResolver;
    private final TraceController traceController;

    @LocalServerPort
    private int port;

    @Test
    void spansOfAServiceJoinTheTraceOfTheRequest() throws IOException, InterruptedException {
        Map<String, List<TraceSpan>> traces = tracesOf("true");
        assertThat(traces).hasSize(1);
        String traceId = traces.keySet().iterator().next();
        assertThat(traceController.list()).first().isEqualTo(new TraceSummary(traceId, "", 0, 0, 0));

        assertThat(export(traceId)).isEqualTo(200);
        assertThat(export(UNRELATED)).isEqualTo(200);

        assertThat(traceController.get(traceId)).singleElement().satisfies(span -> {
            assertThat(span.service()).isEqualTo("orders");
            assertThat(span.name()).isEqualTo("GET /orders");
            assertThat(span.kind()).isEqualTo("SERVER");
            assertThat(span.durationMicros()).isEqualTo(3);
            assertThat(span.attributes()).containsEntry("http.status", "200");
        });
        assertThat(traceController.get(UNRELATED)).isEmpty();
        assertThat(traceController.list())
                .contains(new TraceSummary(traceId, "orders: GET /orders", 1, 0, 3))
                .extracting(TraceSummary::traceId)
                .doesNotContain(UNRELATED);
    }

    @Test
    void untracedPathStartsNoTrace() throws InterruptedException {
        assertThat(tracesOf("false")).isEmpty();
    }

    @Test
    void unreadableExportIsRefused() {
        assertThatThrownBy(() -> traceController.receive(new byte[] {1, 2, 3}, "identity"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Not an OTLP trace export");
    }

    private Map<String, List<TraceSpan>> tracesOf(String traced) throws InterruptedException {
        DimensionPath path = pathResolver.resolve(Map.of("application", "customer"));
        path.instances().getFirst().getMetadata().put(DimensionPath.BASE_URI, "http://localhost:%d".formatted(port));
        path.instances().get(1).getMetadata().put(TraceRequestCustomizer.TRACES, traced);
        FlowExecution execution = flowExecutor.start(scriptCompiler.compile(SCRIPT), path, Map.of());
        assertThat(execution.await(Duration.ofSeconds(20))).isTrue();
        return flowTools.flowTraces(execution.getId());
    }

    private int export(String traceId) throws IOException, InterruptedException {
        ByteString id = ByteString.copyFrom(HexFormat.of().parseHex(traceId));
        Span span = Span.newBuilder()
                .setTraceId(id)
                .setSpanId(id.substring(0, 8))
                .setName("GET /orders")
                .setKind(Span.SpanKind.SPAN_KIND_SERVER)
                .setStartTimeUnixNano(1_000)
                .setEndTimeUnixNano(4_000)
                .addAttributes(KeyValue.newBuilder()
                        .setKey("http.status")
                        .setValue(AnyValue.newBuilder().setIntValue(200)))
                .build();
        ResourceSpans spans = ResourceSpans.newBuilder()
                .setResource(Resource.newBuilder().addAttributes(KeyValue.newBuilder()
                        .setKey("service.name")
                        .setValue(AnyValue.newBuilder().setStringValue("orders"))))
                .addScopeSpans(ScopeSpans.newBuilder().addSpans(span))
                .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:%d/v1/traces".formatted(port)))
                .header("Content-Type", "application/x-protobuf")
                .POST(HttpRequest.BodyPublishers.ofByteArray(
                        ExportTraceServiceRequest.newBuilder().addResourceSpans(spans).build().toByteArray()))
                .build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        }
    }
}
