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

import dev.flowrunner.properties.StorageProperties;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/**
 * Keeps small documents as JSON files under the storage directory.
 */
@Component
@RequiredArgsConstructor
public class JsonFileStore {

    private final StorageProperties storageProperties;
    private final JsonMapper jsonMapper;

    /**
     * A sub-directory of the storage directory, created when missing.
     */
    @SneakyThrows
    public Path directory(String name) {
        return Files.createDirectories(storageProperties.directory().resolve(name));
    }

    @SneakyThrows
    public synchronized <T> Optional<T> read(String name, Class<T> type) {
        Path file = storageProperties.directory().resolve(name);
        if (Files.notExists(file)) {
            return Optional.empty();
        }
        return Optional.of(jsonMapper.readValue(Files.readString(file), type));
    }

    /**
     * Writes a sibling file first, so that a crash never leaves a truncated document.
     */
    @SneakyThrows
    public synchronized void write(String name, Object value) {
        Path file = storageProperties.directory().resolve(name);
        Files.createDirectories(file.getParent());
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temporary, jsonMapper.writeValueAsString(value));
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
