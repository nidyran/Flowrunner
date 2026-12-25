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

import dev.flowrunner.suite.FlowReport;
import dev.flowrunner.suite.SuiteResult;
import lombok.SneakyThrows;
import org.springframework.stereotype.Component;

import java.io.StringWriter;
import java.util.Locale;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

/**
 * Renders a suite in the JUnit XML format build servers understand: one test case per flow and dimension path.
 */
@Component
public class JUnitReportRenderer {

    @SneakyThrows
    public String render(SuiteResult result) {
        StringWriter output = new StringWriter();
        XMLStreamWriter xml = XMLOutputFactory.newFactory().createXMLStreamWriter(output);
        xml.writeStartDocument("UTF-8", "1.0");
        xml.writeStartElement("testsuite");
        xml.writeAttribute("name", "Flowrunner");
        xml.writeAttribute("tests", String.valueOf(result.summary().total()));
        xml.writeAttribute("failures", String.valueOf(result.summary().failed()));
        xml.writeAttribute("errors", "0");
        xml.writeAttribute("skipped", String.valueOf(result.summary().skipped()));
        xml.writeAttribute("time", seconds(result.summary().durationMillis()));
        xml.writeAttribute("timestamp", result.summary().startedAt().toString());
        for (FlowReport flow : result.flows()) {
            writeTestCase(xml, flow);
        }
        xml.writeEndElement();
        xml.writeEndDocument();
        xml.close();
        return output.toString();
    }

    private void writeTestCase(XMLStreamWriter xml, FlowReport flow) throws XMLStreamException {
        xml.writeStartElement("testcase");
        xml.writeAttribute("classname", flow.path());
        xml.writeAttribute("name", flow.friendlyName());
        xml.writeAttribute("time", seconds(flow.durationMillis()));
        if (flow.failed()) {
            xml.writeStartElement("failure");
            xml.writeAttribute("message", printable(flow.errorMessage().lines().findFirst().orElse("Flow failed")));
            xml.writeCharacters(printable(flow.errorMessage()));
            xml.writeEndElement();
        } else if (flow.skipped()) {
            xml.writeEmptyElement("skipped");
        }
        xml.writeEndElement();
    }

    private String seconds(long millis) {
        return String.format(Locale.ROOT, "%.3f", millis / 1000.0);
    }

    /**
     * Drops the control characters XML doesn't allow.
     */
    private String printable(String text) {
        return text.replaceAll("[^\\x09\\x0A\\x0D\\x20-\\uD7FF\\uE000-\\uFFFD]", "");
    }
}
