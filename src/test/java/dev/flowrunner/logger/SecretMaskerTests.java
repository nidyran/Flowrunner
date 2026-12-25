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
package dev.flowrunner.logger;

import static org.assertj.core.api.Assertions.assertThat;

import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.util.List;
import java.util.Set;

/**
 * Covers {@link SecretMasker}: secrets are hidden in each format a log can hold, known values are hidden anywhere,
 * ordinary text is left as it is, and long texts are masked quickly.
 */
@SpringBootTest(properties = "spring.config.location=classpath:/flow-test-execution.yaml")
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class SecretMaskerTests {

    private final SecretMasker secretMasker;

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"password\": \"hunter2x\"}",
            "{\"access_token\" : \"hunter2x\", \"user\": \"kept\"}",
            "{\"clientSecret\": \"a\\\"hunter2x\"}",
            "{\"tokens\": [\"one\", \"hunter2x\"]}",
            "\"{\\\"password\\\":\\\"hunter2x\\\"}\"",
            "<soap:Password type=\"text\">hunter2x</soap:Password>",
            "Headers:\t\tAuthorization=Digest hunter2x\n\t\t\t\tAccept=*/*",
            "HTTP/1.1 200\nSet-Cookie: id=hunter2x; Path=/\nDate: today",
            "Cookies:\t\tid=first\n\t\t\t\tother=hunter2x\nBody:\nkept",
            "Form params:\tuser=kept\n\t\t\t\tnew-password=hunter2x and more",
            "Content-Disposition: form-data; name = password; filename = file\nContent-Type: text/plain\n\nhunter2x\n",
            "GET https://api.example/items?page=2&api_key=hunter2x&size=5",
            "https://user:hunter2x@api.example/",
            "jdbc:postgresql://db/app?user=kept&password=hunter2x",
            "sent Bearer hunter2x-hunter2x-hunter2x",
            "got eyJhbGciOiJub25l.hunter2x.hunter2x"
    })
    void secretsAreHiddenInEveryFormat(String text) {
        assertThat(secretMasker.mask(text, Set.of())).doesNotContain("hunter2x").contains(SecretMasker.MASK);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"user\": \"carol\", \"grant_type\": \"password\", \"count\": 3}",
            "Execution completed with errors.",
            "The password was refused, enter another token",
            "Basic authentication is used",
            "Cookies:\t\t<none>",
            "http://localhost:8080/items?page=2&size=5",
            "select id from account where owner = ?"
    })
    void ordinaryTextIsKept(String text) {
        assertThat(secretMasker.mask(text, Set.of())).isEqualTo(text);
    }

    @Test
    void maskedJsonStaysReadable() {
        assertThat(secretMasker.mask("{\"pin-token\": 123, \"user\": \"carol\", \"password\": \"a\"}", Set.of()))
                .isEqualTo("{\"pin-token\": \"***\", \"user\": \"carol\", \"password\": \"***\"}");
    }

    @Test
    void knownSecretsAreHiddenAnywhereLongestFirst() {
        assertThat(secretMasker.mask("echo abcdef and abcdef-long", List.of("abcdef", "abcdef-long")))
                .isEqualTo("echo *** and ***");
    }

    @Test
    void shortOrMaskedValuesAreNotSearchedFor() {
        assertThat(SecretMasker.isSearchable("a")).isFalse();
        assertThat(SecretMasker.isSearchable(null)).isFalse();
        assertThat(SecretMasker.isSearchable("hunter2x")).isTrue();
    }

    @Test
    @Timeout(10)
    void longTextsAreMaskedQuickly() {
        String text = "{\"data\": \"%s\", \"password\": \"hunter2x\"}".formatted("a-\\\\token?".repeat(100_000));

        assertThat(secretMasker.mask(text, Set.of())).doesNotContain("hunter2x");
    }
}
