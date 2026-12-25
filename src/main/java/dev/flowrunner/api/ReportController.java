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

import dev.flowrunner.report.ReportPage;
import dev.flowrunner.report.ReportScheduler;
import dev.flowrunner.report.ReportService;
import dev.flowrunner.report.ReportStatus;
import dev.flowrunner.suite.SuiteRunner;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Runs suites and gives access to their reports.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/reports")
@ConditionalOnBooleanProperty(name = "flowrunner.headless.enabled", havingValue = false, matchIfMissing = true)
public class ReportController {

    private static final String HTML = ".html";

    private final ReportService reportService;
    private final ReportScheduler reportScheduler;
    private final SuiteRunner suiteRunner;

    @GetMapping
    public ReportPage list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return reportService.list(page, size);
    }

    @GetMapping("/status")
    public ReportStatus status() {
        ReportScheduler.Schedule schedule = reportScheduler.schedule();
        return new ReportStatus(
                reportService.isRunning(),
                reportService.completedFlows(),
                suiteRunner.plan().size(),
                schedule.enabled(),
                schedule.intervalSeconds(),
                reportScheduler.nextRunAt());
    }

    @PostMapping("/run")
    public ResponseEntity<Void> run(
            @RequestParam(defaultValue = "false") boolean stopOnFailure,
            @RequestParam(required = false) String resumeFrom) {
        return acceptedOrConflict(reportService.start(stopOnFailure, resumeFrom));
    }

    @PostMapping("/cancel")
    public ResponseEntity<Void> cancel() {
        return acceptedOrConflict(reportService.cancel());
    }

    @PutMapping("/schedule")
    public ReportStatus schedule(@RequestBody ReportScheduler.Schedule schedule) {
        reportScheduler.update(schedule);
        return status();
    }

    @GetMapping(value = "/latest", produces = MediaType.TEXT_HTML_VALUE)
    public Resource latest() {
        return new FileSystemResource(reportService.latest(HTML));
    }

    @GetMapping(value = "/{name}", produces = MediaType.TEXT_HTML_VALUE)
    public Resource html(@PathVariable String name) {
        return new FileSystemResource(reportService.find(name, HTML));
    }

    @GetMapping(value = "/{name}/junit", produces = MediaType.APPLICATION_XML_VALUE)
    public Resource junit(@PathVariable String name) {
        return new FileSystemResource(reportService.find(name, ".xml"));
    }

    private ResponseEntity<Void> acceptedOrConflict(boolean accepted) {
        if (accepted) {
            return ResponseEntity.accepted().build();
        }
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }
}
