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

import org.apache.commons.lang3.StringUtils;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Hides secrets in texts: values whose name contains one of the sensitive words, in JSON, XML, headers, cookies, forms
 * and URLs, credentials recognizable by their shape, and values known to be secret.
 */
public class SecretMasker {

    public static final String MASK = "***";
    public static final List<String> DEFAULT_WORDS =
            List.of("password", "passwd", "secret", "token", "authorization", "api-key", "cookie", "session-id");

    /** Shorter values are too likely to be part of other words. */
    private static final int MIN_KNOWN_LENGTH = 6;
    private static final String SEPARATORS = "[-_. ]";
    private static final String MASK_AFTER_NAME = "$1" + MASK;

    private final List<String> words;
    private final List<Rule> rules;

    public SecretMasker(List<String> sensitiveWords) {
        words = sensitiveWords.stream().map(SecretMasker::normalize).filter(StringUtils::isNotEmpty).toList();
        rules = Stream.concat(namedRules(sensitiveWords), shapeRules()).toList();
    }

    public boolean isSensitive(String name) {
        String normalized = normalize(name);
        return words.stream().anyMatch(normalized::contains);
    }

    public String mask(String text, Collection<String> knownSecrets) {
        if (StringUtils.isEmpty(text)) {
            return text;
        }
        String masked = text;
        // Longest first, because a secret can contain another one
        List<String> secrets = knownSecrets.stream()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .toList();
        for (String secret : secrets) {
            masked = masked.replace(secret, MASK);
        }
        for (Rule rule : rules) {
            masked = rule.pattern().matcher(masked).replaceAll(rule.replacement());
        }
        return masked;
    }

    /**
     * Whether a value can be searched for in any text without hiding ordinary words.
     */
    static boolean isSearchable(String secret) {
        return StringUtils.length(StringUtils.strip(secret)) >= MIN_KNOWN_LENGTH && !MASK.equals(secret);
    }

    private static Stream<Rule> namedRules(List<String> sensitiveWords) {
        String alternatives = sensitiveWords.stream()
                .map(word -> Stream.of(word.split(SEPARATORS))
                        .filter(StringUtils::isNotEmpty)
                        .map(Pattern::quote)
                        .collect(Collectors.joining(SEPARATORS + "?")))
                .filter(StringUtils::isNotEmpty)
                .collect(Collectors.joining("|"));
        if (alternatives.isEmpty()) {
            return Stream.empty();
        }
        // Lengths are bounded so that long texts are read in linear time
        String name = "[\\w.\\-\\[\\]]{0,80}?(?:" + alternatives + ")[\\w.\\-\\[\\]]{0,80}";
        return Stream.of(
                // JSON: strings, numbers and arrays of plain values
                rule("(\"" + name + "\"\\s*:\\s*)(?:\"[^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+\"|-?\\d[\\d.eE+\\-]*|\\[[^\\[\\]{}]*+])",
                        "$1\"" + MASK + "\""),
                // JSON inside a JSON string
                rule("(\\\\\"" + name + "\\\\\"\\s*:\\s*\\\\\")[^\"\\\\]*+", MASK_AFTER_NAME),
                rule("(<(?:\\w+:)?(" + name + ")(?:\\s[^<>]*)?>)[^<]*+(?=</)", MASK_AFTER_NAME),
                // Multipart: the value follows the headers of its part
                rule("(Content-Disposition:[^\\n]*?name ?= ?\"?" + name + "\"?[^\\n]*\\n(?:[^\\n]*\\S[^\\n]*\\n){0,5}?\\s*\\n\\s*)[^\\n]++",
                        MASK_AFTER_NAME),
                // One per line: headers, and the parameters listed by REST Assured
                rule("((?:^|\\t)[ \\t]*" + name + "[ \\t]*[=:][ \\t]*)[^\\s<][^\\n]*+", MASK_AFTER_NAME),
                rule("([?&;]" + name + "=)[^&;\\s\"'<>]*+", MASK_AFTER_NAME));
    }

    private static Stream<Rule> shapeRules() {
        return Stream.of(
                rule("((?:^|\\n)Cookies:\\t+)[^\\s<][^\\n]*+(?:\\n\\t+[^\\n]*+)*+", MASK_AFTER_NAME),
                rule("(\\b(?:Bearer|Basic) +)[\\w+/.~=\\-]{16,}+", MASK_AFTER_NAME),
                rule("\\beyJ[\\w\\-]{8,}+\\.[\\w\\-]++\\.[\\w\\-]*+", MASK),
                rule("(://[^\\s:/@\"']{1,200}:)[^\\s/@\"']{1,200}@", MASK_AFTER_NAME + "@"));
    }

    private static Rule rule(String regex, String replacement) {
        return new Rule(Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.MULTILINE), replacement);
    }

    private static String normalize(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll(SEPARATORS, "");
    }

    private record Rule(Pattern pattern, String replacement) {
    }
}
