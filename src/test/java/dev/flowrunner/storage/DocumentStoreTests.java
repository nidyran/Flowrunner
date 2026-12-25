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
package dev.flowrunner.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.flowrunner.api.DocumentController;
import dev.flowrunner.logger.FlowExecutionLogger;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.NoSuchElementException;

/**
 * Covers documents attached by flows: they are linked from the log and served sandboxed, unsafe characters of their
 * name are replaced, and names that aren't those of documents are refused.
 */
@SpringBootTest(properties = "spring.config.location=classpath:/flow-test-execution.yaml")
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class DocumentStoreTests {

    private final DocumentStore documentStore;
    private final DocumentController documentController;

    @BeforeEach
    void startLog() {
        FlowExecutionLogger.setLogger(new FlowExecutionLogger.Logger());
    }

    @AfterEach
    void clearLog() {
        FlowExecutionLogger.clear();
    }

    @Test
    void attachedDocumentIsLinkedFromTheLogAndServed() throws IOException {
        String stored = documentStore.attach("../my receipt.pdf", "content".getBytes(StandardCharsets.UTF_8));

        assertThat(stored).endsWith("-.._my_receipt.pdf");
        assertThat(FlowExecutionLogger.getLogger().snapshot().getFirst().getMetadata())
                .containsEntry("documentPath", stored);
        ResponseEntity<Resource> response = documentController.download(stored);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PDF);
        assertThat(response.getHeaders().getFirst("Content-Security-Policy")).isEqualTo("sandbox");
        assertThat(response.getBody().getContentAsString(StandardCharsets.UTF_8)).isEqualTo("content");
    }

    @Test
    void otherFilesAreRefused() {
        for (String name : new String[] {"..", ".", "../stats.json", "missing.pdf"}) {
            assertThatThrownBy(() -> documentStore.find(name))
                    .isInstanceOf(NoSuchElementException.class)
                    .hasMessage("Unknown document '%s'".formatted(name));
        }
    }
}
