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
package dev.flowrunner.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * @param maxReports how many reports are kept; older ones are deleted
 * @param schedule   initial schedule, until another one is saved from the UI
 */
@ConfigurationProperties(prefix = "flowrunner.reports")
public record ReportProperties(
        @DefaultValue("100") int maxReports, @DefaultValue Schedule schedule, @DefaultValue Ntfy ntfy) {

    /**
     * @param interval     time between the end of a run and the start of the next one
     * @param initialDelay time between the startup of the application and the first run
     */
    public record Schedule(
            @DefaultValue("false") boolean enabled,
            @DefaultValue("1h") Duration interval,
            @DefaultValue("1m") Duration initialDelay) {
    }

    /**
     * Notification sent to an ntfy topic after each report.
     *
     * @param reportBaseUrl public address of this application, to link the report from the notification
     */
    public record Ntfy(
            @DefaultValue("false") boolean enabled,
            @DefaultValue("https://ntfy.sh") String url,
            String topic,
            String reportBaseUrl) {
    }
}
