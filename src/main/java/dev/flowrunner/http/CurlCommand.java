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

import dev.flowrunner.logger.SecretMasker;
import io.restassured.specification.FilterableRequestSpecification;
import io.restassured.specification.MultiPartSpecification;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Renders a request as a cURL command for a POSIX shell, without its secrets.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class CurlCommand {

    static String of(FilterableRequestSpecification request, SecretMasker masker) {
        List<String> arguments = new ArrayList<>();
        arguments.add("curl -X %s %s".formatted(request.getMethod(), quote(maskText(masker, request.getURI()))));
        boolean multipart = !request.getMultiPartParams().isEmpty();
        request.getHeaders().asList().stream()
                // cURL generates the multipart content type itself, with its boundary
                .filter(header -> !multipart || !"Content-Type".equalsIgnoreCase(header.getName()))
                .forEach(header -> arguments.add("-H " + quote(header.getName() + ": " + maskValue(masker, header.getName(), header.getValue()))));
        if (request.getCookies().exist()) {
            String cookies = request.getCookies().asList().stream()
                    .map(cookie -> cookie.getName() + "=" + SecretMasker.MASK)
                    .collect(Collectors.joining("; "));
            arguments.add("-b " + quote(cookies));
        }
        request.getFormParams().forEach((name, value) -> arguments.add("--data-urlencode " + quote(name + "=" + maskValue(masker, name, value))));
        request.getMultiPartParams().forEach(part -> arguments.add("-F " + quote(render(part, masker))));
        Object body = request.getBody();
        if (body != null) {
            arguments.add("--data-raw " + quote(maskText(masker, String.valueOf(body))));
        }
        return String.join(" \\\n  ", arguments);
    }

    private static String render(MultiPartSpecification part, SecretMasker masker) {
        if (StringUtils.isNotEmpty(part.getFileName())) {
            return "%s=@%s".formatted(part.getControlName(), part.getFileName());
        }
        return "%s=%s".formatted(part.getControlName(), maskValue(masker, part.getControlName(), part.getContent()));
    }

    /**
     * Values are masked before they are quoted: quotes would hide where a value ends.
     */
    private static String maskValue(SecretMasker masker, String name, Object value) {
        if (masker.isSensitive(name)) {
            return SecretMasker.MASK;
        }
        return maskText(masker, String.valueOf(value));
    }

    private static String maskText(SecretMasker masker, String text) {
        return masker.mask(text, List.of());
    }

    private static String quote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }
}
