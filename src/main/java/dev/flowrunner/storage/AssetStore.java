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

import dev.flowrunner.http.FilePart;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.NoSuchElementException;

/**
 * Files that flows upload, put by hand in the folder {@code assets} of the storage directory.
 */
@Component
@RequiredArgsConstructor
public class AssetStore {

    public static final String DIRECTORY = "assets";

    private final JsonFileStore fileStore;

    @SneakyThrows
    public FilePart read(String name) {
        Path file = fileStore.directory(DIRECTORY).resolve(checked(name));
        if (!Files.isRegularFile(file)) {
            throw new NoSuchElementException("No file '%s' in '%s'".formatted(name, file.getParent()));
        }
        String contentType = MediaTypeFactory.getMediaType(name)
                .orElse(MediaType.APPLICATION_OCTET_STREAM)
                .toString();
        return new FilePart(name, contentType, Files.readAllBytes(file));
    }

    private static String checked(String name) {
        if (StringUtils.containsAny(name, "/\\:") || StringUtils.containsOnly(name, '.')) {
            throw new IllegalArgumentException("'%s' is not a file name".formatted(name));
        }
        return name;
    }
}
