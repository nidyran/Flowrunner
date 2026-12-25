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
package dev.flowrunner.report;

import dev.flowrunner.storage.JsonFileStore;
import dev.flowrunner.suite.SuiteResult;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.stereotype.Component;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/**
 * Writes the outcome of a suite as a web page to read, a JUnit XML file for build servers and a JSON summary.
 */
@Component
@RequiredArgsConstructor
public class ReportWriter {

    static final String DIRECTORY = "reports";
    static final String HTML = ".html";
    static final String JUNIT = ".xml";
    static final String SUMMARY = ".json";

    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("'report-'yyyyMMdd-HHmmss-SSS");

    private final JsonFileStore fileStore;
    private final ITemplateEngine templateEngine;
    private final JUnitReportRenderer junitRenderer;

    /**
     * @return the name of the report, common to its files
     */
    @SneakyThrows
    public String write(SuiteResult result) {
        String name = NAME.format(result.summary().startedAt().atZone(ZoneId.systemDefault()));
        Path directory = fileStore.directory(DIRECTORY);
        String html = templateEngine.process("report", new Context(Locale.ENGLISH, Map.of(
                "result", result,
                "startedAt", DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                        .format(result.summary().startedAt().atZone(ZoneId.systemDefault())))));
        Files.writeString(directory.resolve(name + HTML), html);
        Files.writeString(directory.resolve(name + JUNIT), junitRenderer.render(result));
        fileStore.write(DIRECTORY + "/" + name + SUMMARY, result.summary());
        return name;
    }
}
