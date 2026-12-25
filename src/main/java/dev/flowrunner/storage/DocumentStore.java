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

import dev.flowrunner.logger.FlowExecutionLogger;
import dev.flowrunner.logger.FlowExecutionLogger.LogEntryType;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * Keeps the documents flows receive or generate, e.g. PDF receipts, so that they can be opened from the log.
 */
@Component
@RequiredArgsConstructor
public class DocumentStore {

    private static final String DIRECTORY = "documents";

    private final JsonFileStore fileStore;

    /**
     * Saves a document and links it from the log of the running flow.
     *
     * @param name file name shown to the user, whose extension tells how to open it
     * @return the name the document is stored under
     */
    @SneakyThrows
    public String attach(String name, byte[] content) {
        String safeName = name.replaceAll("[^A-Za-z0-9._-]", "_");
        String storedName = "%s-%s".formatted(UUID.randomUUID().toString().substring(0, 8), safeName);
        Files.write(fileStore.directory(DIRECTORY).resolve(storedName), content);
        FlowExecutionLogger.pushData(
                "Document saved: " + name, LogEntryType.INFO, Map.of("documentPath", storedName));
        return storedName;
    }

    public Path find(String storedName) {
        Path directory = fileStore.directory(DIRECTORY);
        if (!storedName.matches("[A-Za-z0-9._-]+") || StringUtils.containsOnly(storedName, '.')
                || Files.notExists(directory.resolve(storedName))) {
            throw new NoSuchElementException("Unknown document '%s'".formatted(storedName));
        }
        return directory.resolve(storedName);
    }
}
