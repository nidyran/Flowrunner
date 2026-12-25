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

import com.google.protobuf.ByteString;
import dev.flowrunner.logger.SecretMasker;
import io.opentelemetry.proto.collector.trace.v1.ExportTraceServiceRequest;
import io.opentelemetry.proto.common.v1.AnyValue;
import io.opentelemetry.proto.common.v1.KeyValue;
import io.opentelemetry.proto.trace.v1.ResourceSpans;
import io.opentelemetry.proto.trace.v1.Span;
import io.opentelemetry.proto.trace.v1.Status;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Reads the spans that OpenTelemetry agents export.
 */
@Component
@RequiredArgsConstructor
public class OtlpReader {

    private static final String SERVICE_NAME = "service.name";

    private final SecretMasker secretMasker;

    public List<TraceSpan> read(byte[] request, String encoding) {
        try (InputStream input = decode(request, encoding)) {
            return ExportTraceServiceRequest.parseFrom(input).getResourceSpansList().stream()
                    .flatMap(resource -> resource.getScopeSpansList().stream()
                            .flatMap(scope -> scope.getSpansList().stream())
                            .map(span -> toSpan(serviceOf(resource), span)))
                    .toList();
        } catch (IOException e) {
            throw new IllegalArgumentException("Not an OTLP trace export: %s".formatted(e.getMessage()), e);
        }
    }

    private static InputStream decode(byte[] request, String encoding) throws IOException {
        InputStream input = new ByteArrayInputStream(request);
        if ("gzip".equalsIgnoreCase(encoding)) {
            return new GZIPInputStream(input);
        }
        return input;
    }

    private TraceSpan toSpan(String service, Span span) {
        return new TraceSpan(
                hex(span.getTraceId()),
                hex(span.getSpanId()),
                hex(span.getParentSpanId()),
                service,
                span.getName(),
                span.getKind().name().replace("SPAN_KIND_", ""),
                span.getStartTimeUnixNano(),
                (span.getEndTimeUnixNano() - span.getStartTimeUnixNano()) / 1_000,
                span.getStatus().getCode() == Status.StatusCode.STATUS_CODE_ERROR,
                secretMasker.mask(span.getStatus().getMessage(), List.of()),
                valuesOf(span.getAttributesList()));
    }

    private String serviceOf(ResourceSpans resource) {
        return valuesOf(resource.getResource().getAttributesList()).getOrDefault(SERVICE_NAME, "unknown");
    }

    private Map<String, String> valuesOf(List<KeyValue> attributes) {
        Map<String, String> values = new LinkedHashMap<>();
        attributes.forEach(attribute -> values.put(
                attribute.getKey(), masked(attribute.getKey(), textOf(attribute.getValue()))));
        return values;
    }

    private String masked(String name, String value) {
        if (secretMasker.isSensitive(name)) {
            return SecretMasker.MASK;
        }
        return secretMasker.mask(value, List.of());
    }

    private static String textOf(AnyValue value) {
        return switch (value.getValueCase()) {
            case STRING_VALUE -> value.getStringValue();
            case BOOL_VALUE -> String.valueOf(value.getBoolValue());
            case INT_VALUE -> String.valueOf(value.getIntValue());
            case DOUBLE_VALUE -> String.valueOf(value.getDoubleValue());
            default -> value.toString().strip();
        };
    }

    private static String hex(ByteString bytes) {
        return HexFormat.of().formatHex(bytes.toByteArray());
    }
}
