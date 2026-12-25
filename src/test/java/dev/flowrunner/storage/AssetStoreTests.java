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

import dev.flowrunner.http.FilePart;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;

import java.io.IOException;
import java.nio.file.Files;
import java.util.NoSuchElementException;

/**
 * Covers {@link AssetStore}: files are read with their media type, missing ones are reported, and names can't lead out
 * of the folder.
 */
@SpringBootTest(properties = {
        "spring.config.location=classpath:/flow-test-execution.yaml",
        "flowrunner.storage.directory=target/flowrunner-storage/assets"
})
@RequiredArgsConstructor
@TestConstructor(autowireMode = AutowireMode.ALL)
class AssetStoreTests {

    private final AssetStore assetStore;
    private final JsonFileStore fileStore;

    @Test
    void fileIsReadWithItsMediaType() throws IOException {
        Files.writeString(fileStore.directory(AssetStore.DIRECTORY).resolve("note.txt"), "hello");

        FilePart file = assetStore.read("note.txt");

        assertThat(file.toString()).isEqualTo("note.txt (text/plain, 5 bytes)");
        assertThat(file.content()).asString().isEqualTo("hello");
    }

    @Test
    void missingFileIsReported() {
        assertThatThrownBy(() -> assetStore.read("missing.png"))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageStartingWith("No file 'missing.png' in ");
    }

    @ParameterizedTest
    @ValueSource(strings = {"../stats.json", "..", "folder\\file", "C:file", ""})
    void namesOutsideTheFolderAreRefused(String name) {
        assertThatThrownBy(() -> assetStore.read(name))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("'%s' is not a file name".formatted(name));
    }
}
