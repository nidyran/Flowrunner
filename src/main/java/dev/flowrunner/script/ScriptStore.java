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
package dev.flowrunner.script;

import dev.flowrunner.handlers.FlowRunnerRegistry;
import dev.flowrunner.properties.ScriptProperties;
import dev.flowrunner.storage.JsonFileStore;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Owns the flow scripts and keeps the flow registry in step with them. Bundled scripts must be valid for the
 * application to start; an invalid script of the storage directory is skipped with an error in the application log.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScriptStore {

    private static final String DIRECTORY = "flows";
    private static final String EXTENSION = ".groovy";

    private final ScriptCompiler compiler;
    private final FlowRunnerRegistry flowRegistry;
    private final JsonFileStore fileStore;
    private final ResourcePatternResolver resourceResolver;
    private final ScriptProperties scriptProperties;
    private final Map<String, StoredScript> bundled = new TreeMap<>();
    private final Map<String, StoredScript> active = new TreeMap<>();
    /** Files keep their place, so that scripts can be sorted into sub-folders. */
    private final Map<String, Path> files = new TreeMap<>();

    @PostConstruct
    @SneakyThrows
    synchronized void load() {
        for (Resource resource : resourceResolver.getResources(scriptProperties.location())) {
            loadBundled(resource);
        }
        reload();
    }

    /**
     * Loads the scripts of the storage directory again, after files were added, changed or deleted there.
     */
    @SneakyThrows
    public synchronized void reload() {
        files.clear();
        List<String> saved = active.values().stream()
                .filter(script -> script.source() != ScriptSource.BUNDLED)
                .map(StoredScript::type)
                .toList();
        saved.forEach(this::deactivate);
        try (Stream<Path> scripts = Files.walk(fileStore.directory(DIRECTORY))) {
            scripts.filter(file -> file.toString().endsWith(EXTENSION)).sorted().forEach(this::loadSaved);
        }
    }

    public synchronized List<StoredScript> findAll() {
        return List.copyOf(active.values());
    }

    public synchronized StoredScript get(String type) {
        return Optional.ofNullable(active.get(type))
                .orElseThrow(() -> new NoSuchElementException("Unknown script '%s'".formatted(type)));
    }

    /**
     * Adds a script, or replaces the one of the same type.
     *
     * @param revision revision the changes were made on, blank for a new script. Refused when it is outdated, so that
     *                 nobody overwrites the changes of someone else unknowingly
     */
    @SneakyThrows
    public synchronized StoredScript save(String script, String revision) {
        ScriptedFlow flow = compiler.compile(script);
        String type = flow.type();
        String current = Optional.ofNullable(active.get(type)).map(StoredScript::revision).orElse("");
        if (!current.equals(StringUtils.defaultString(revision))) {
            throw new IllegalArgumentException(
                    "Script '%s' was changed or created meanwhile, reload it first".formatted(type));
        }
        StoredScript stored = stored(flow, script, savedSource(type));
        flowRegistry.register(flow);
        Path file = files.computeIfAbsent(type, key -> fileStore.directory(DIRECTORY).resolve(key + EXTENSION));
        Files.writeString(file, script);
        active.put(type, stored);
        return stored;
    }

    /**
     * Deletes a saved script. The bundled one it replaced, if any, is used again.
     */
    @SneakyThrows
    public synchronized void delete(String type) {
        if (get(type).source() == ScriptSource.BUNDLED) {
            throw new IllegalArgumentException("Script '%s' is bundled and can't be deleted".formatted(type));
        }
        Files.deleteIfExists(files.remove(type));
        deactivate(type);
    }

    @SneakyThrows
    private void loadBundled(Resource resource) {
        String script = resource.getContentAsString(StandardCharsets.UTF_8);
        try {
            StoredScript stored = stored(compiler.compile(script), script, ScriptSource.BUNDLED);
            if (bundled.putIfAbsent(stored.type(), stored) != null) {
                throw new IllegalArgumentException("Another script has the type '%s'".formatted(stored.type()));
            }
            activate(stored);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Invalid flow script %s: %s".formatted(resource, e.getMessage()), e);
        }
    }

    private void loadSaved(Path file) {
        try {
            String script = Files.readString(file);
            ScriptedFlow flow = compiler.compile(script);
            if (files.containsKey(flow.type())) {
                throw new IllegalArgumentException("Its type is also the one of " + files.get(flow.type()));
            }
            activate(stored(flow, script, savedSource(flow.type())));
            files.put(flow.type(), file);
        } catch (IOException | RuntimeException e) {
            log.error("Flow script {} skipped: {}", file, e.getMessage());
        }
    }

    /**
     * Removes a saved script, and uses the bundled one it replaced again.
     */
    private void deactivate(String type) {
        active.remove(type);
        flowRegistry.unregister(type);
        StoredScript original = bundled.get(type);
        if (original != null) {
            activate(original);
        }
    }

    private void activate(StoredScript stored) {
        flowRegistry.register(stored.flow());
        active.put(stored.type(), stored);
    }

    private ScriptSource savedSource(String type) {
        if (bundled.containsKey(type)) {
            return ScriptSource.OVERRIDE;
        }
        return ScriptSource.SAVED;
    }

    private StoredScript stored(ScriptedFlow flow, String script, ScriptSource source) {
        String revision = DigestUtils.md5DigestAsHex(script.getBytes(StandardCharsets.UTF_8));
        return new StoredScript(flow.type(), flow.friendlyName(), source, revision, script, flow);
    }
}
