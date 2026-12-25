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

import dev.flowrunner.properties.ReportProperties;
import dev.flowrunner.suite.SuiteSummary;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Sends the figures of each report to an ntfy topic. A failed notification never affects the report.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnBooleanProperty(name = "flowrunner.reports.ntfy.enabled")
public class NtfyNotifier {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final ReportProperties reportProperties;

    @EventListener
    public void onReportCompleted(ReportCompletedEvent event) {
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build()) {
            HttpResponse<Void> response =
                    client.send(notification(event.report()), HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() >= 400) {
                log.warn("Notification refused with status {}", response.statusCode());
            }
        } catch (IOException | IllegalArgumentException e) {
            log.warn("Notification not sent: {}", e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private HttpRequest notification(StoredReport report) {
        ReportProperties.Ntfy ntfy = reportProperties.ntfy();
        SuiteSummary summary = report.summary();
        String body = "%d of %d flows passed, %d failed, %d skipped in %d s (%d requests)".formatted(
                summary.passed(), summary.total(), summary.failed(), summary.skipped(),
                summary.durationMillis() / 1000, summary.totalRequests());
        HttpRequest.Builder request = HttpRequest
                .newBuilder(URI.create("%s/%s".formatted(StringUtils.stripEnd(ntfy.url(), "/"), ntfy.topic())))
                .timeout(TIMEOUT)
                .header("Title", "Flowrunner report: %d%%".formatted(summary.successRate()))
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (StringUtils.isNotBlank(ntfy.reportBaseUrl())) {
            request.header("Click", "%s/reports/%s".formatted(
                    StringUtils.stripEnd(ntfy.reportBaseUrl(), "/"), report.name()));
        }
        return request.build();
    }
}
