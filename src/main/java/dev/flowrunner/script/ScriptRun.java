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

import dev.flowrunner.execution.Credentials;
import dev.flowrunner.execution.DimensionPath;
import dev.flowrunner.execution.ExecutionContext;
import dev.flowrunner.execution.FlowSupport;
import dev.flowrunner.handlers.FlowRunnerHandler;
import dev.flowrunner.http.FilePart;
import dev.flowrunner.http.FlowRequest;
import dev.flowrunner.http.Paging;
import dev.flowrunner.logger.FlowExecutionLogger;
import groovy.lang.Closure;
import io.restassured.http.Header;
import io.restassured.response.Response;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import net.datafaker.Faker;
import org.codehaus.groovy.runtime.typehandling.DefaultTypeTransformation;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One execution of a flow script: the verbs and variables its body can use.
 */
@RequiredArgsConstructor
public class ScriptRun {

    private static final Set<String> PAGING_OPTIONS =
            Set.of("items", "page", "size", "firstPage", "pageSize", "maxPages");
    private static final Set<String> API_OPTIONS =
            Set.of("query", "headers", "form", "parts", "body", "contentType", "expect");
    private static final Pattern DURATION = Pattern.compile("(\\d+)\\s*(ms|s|m)");

    private final ScriptTools tools;
    /** Parameters the flow was started with, defaults included. */
    @Getter
    private final Map<String, String> params;
    /** Values shared by the steps, see {@link #set}. */
    @Getter
    private final Map<String, Object> vars = new LinkedHashMap<>();
    /** Values saved by each step, see {@link #save}. */
    @Getter
    private final Map<String, Map<String, Object>> steps = new LinkedHashMap<>();
    private final Deque<String> openSteps = new ArrayDeque<>();
    private Faker faker;
    private Random random;

    /** Dimension path the flow currently runs on. */
    public DimensionPath getPath() {
        return ExecutionContext.current().getPath();
    }

    /** Attribute of the current path, or null. */
    public String attribute(String name) {
        return getPath().attribute(name).orElse(null);
    }

    public void step(String id, Closure<?> body) {
        step(Map.of(), id, body);
    }

    /**
     * Runs a part of the flow in its own log section.
     *
     * @param options {@code name} shown in the log, and {@code continueOnFailure}
     */
    public void step(Map<String, Object> options, String id, Closure<?> body) {
        rejectUnknown("step", options, Set.of("name", "continueOnFailure"));
        FlowExecutionLogger.section(String.valueOf(options.getOrDefault("name", id)));
        openSteps.push(id);
        try {
            body.call();
            FlowExecutionLogger.success("Step '%s' passed".formatted(id));
        } catch (AssertionError | Exception e) {
            if (!isTrue(options.get("continueOnFailure"))) {
                throw new AssertionError("Step '%s' failed: %s".formatted(id, e.getMessage()), e);
            }
            FlowExecutionLogger.warn("Step '%s' failed, continuing: %s".formatted(id, e.getMessage()));
        } finally {
            openSteps.pop();
        }
        FlowExecutionLogger.endSection();
    }

    /** Stores values for the following steps, read as {@code vars.name}. */
    public void set(Map<String, Object> values) {
        vars.putAll(values);
        FlowExecutionLogger.getLogger().hideSensitive(values);
    }

    /** Stores values of the current step, read as {@code steps.stepId.name}. */
    public void save(Map<String, Object> values) {
        if (openSteps.isEmpty()) {
            throw new IllegalStateException("save can only be used in a step");
        }
        steps.computeIfAbsent(openSteps.peek(), id -> new LinkedHashMap<>()).putAll(values);
        FlowExecutionLogger.getLogger().hideSensitive(values);
    }

    public Map<String, Object> api(String method, String path) {
        return api(Map.of(), method, path);
    }

    /**
     * Sends a request in the session of the flow.
     *
     * @param options {@code query}, {@code headers}, {@code form}, {@code parts}, {@code body}, {@code contentType}
     *                and {@code expect}, the list of statuses expected instead of any below 400
     * @return {@code status}, {@code headers}, {@code raw} and {@code body}, which is parsed when it is JSON
     */
    public Map<String, Object> api(Map<String, Object> options, String method, String path) {
        rejectUnknown("api", options, API_OPTIONS);
        return view(requestOf(options, method, path).build().execute());
    }

    public List<Object> apiPages(String method, String path) {
        return apiPages(Map.of(), method, path);
    }

    /**
     * Sends a request once per page and returns the items of all pages.
     */
    public List<Object> apiPages(Map<String, Object> options, String method, String path) {
        Set<String> known = new TreeSet<>(API_OPTIONS);
        known.addAll(PAGING_OPTIONS);
        rejectUnknown("apiPages", options, known);
        Paging paging = Paging.builder()
                .pageParameter(options.getOrDefault("page", "page").toString())
                .sizeParameter(options.getOrDefault("size", "size").toString())
                .firstPage(intOption(options, "firstPage", 0))
                .pageSize(intOption(options, "pageSize", 50))
                .maxPages(intOption(options, "maxPages", 20))
                .build();
        return requestOf(options, method, path)
                .jsonPointer(options.getOrDefault("items", "").toString())
                .build()
                .getAllPages(paging, Object.class);
    }

    private FlowRequest.FlowRequestBuilder requestOf(Map<String, Object> options, String method, String path) {
        FlowRequest.FlowRequestBuilder request = tools.requestFactory().request().method(method).path(path)
                .queryParams(mapOption(options, "query"))
                .formParams(textOption(options, "form"))
                .headers(textOption(options, "headers"))
                .parts(mapOption(options, "parts"))
                .payload(plainValue(options.get("body")));
        if (options.get("contentType") != null) {
            request.contentType(options.get("contentType").toString());
        }
        if (options.get("expect") instanceof Collection<?> statuses) {
            request.expectedStatuses(statuses.stream().map(status -> Integer.valueOf(status.toString())).toList());
        }
        return request;
    }

    /** Fails the flow unless the condition is true, not null and not empty. */
    public void check(Object condition, Object message) {
        if (!isTrue(condition)) {
            throw new AssertionError(message);
        }
    }

    public Object poll(Closure<?> body) {
        return poll(Map.of(), body);
    }

    /**
     * Calls the body until it returns something true.
     *
     * @param options {@code attempts}, 5 by default, and {@code every}, {@code 2s} by default
     */
    public Object poll(Map<String, Object> options, Closure<?> body) {
        rejectUnknown("poll", options, Set.of("attempts", "every"));
        int attempts = Integer.parseInt(options.getOrDefault("attempts", 5).toString());
        for (int attempt = 1; attempt <= attempts; attempt++) {
            Object result = body.call();
            if (isTrue(result)) {
                return result;
            }
            FlowExecutionLogger.info("Attempt %d of %d: not there yet".formatted(attempt, attempts));
            if (attempt < attempts) {
                pause(options.getOrDefault("every", "2s").toString());
            }
        }
        throw new AssertionError("Condition not met after %d attempts".formatted(attempts));
    }

    /** Waits for a duration such as {@code 500ms}, {@code 2s} or {@code 1m}. */
    public void pause(String duration) {
        try {
            Thread.sleep(parse(duration));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            FlowExecutionLogger.getLogger().checkNotCancelled();
            throw new IllegalStateException("Interrupted while waiting", e);
        }
    }

    /** Moves to another value of one dimension, and logs in there. */
    public void switchTo(String dimension, String key) {
        tools.sessionManager().switchTo(dimension, key);
        tools.sessionManager().join();
    }

    public void login() {
        tools.sessionManager().join();
    }

    public void login(String username, String password) {
        tools.sessionManager().join(new Credentials(username, password));
    }

    public void logout() {
        tools.sessionManager().logout();
    }

    public void incognito() {
        tools.sessionManager().incognito();
    }

    public void runFlow(String type) {
        runFlow(Map.of(), type);
    }

    /** Runs another flow in the session of this one, with the given parameters. */
    public void runFlow(Map<String, Object> parameters, String type) {
        FlowRunnerHandler handler = tools.flowRegistry().get(type);
        List<String> obstacles = FlowSupport.findObstacles(handler, getPath());
        if (!obstacles.isEmpty()) {
            throw new IllegalArgumentException(String.join("; ", obstacles));
        }
        handler.run(text(parameters));
    }

    /** Queries the database of the current path. */
    public List<Map<String, Object>> sql(String statement, Object... parameters) {
        return tools.sqlClient().query(statement, plain(parameters));
    }

    /** Changes data in the database of the current path, and returns how many rows were affected. */
    public int sqlUpdate(String statement, Object... parameters) {
        return tools.sqlClient().update(statement, plain(parameters));
    }

    /** Saves a document and links it from the log. */
    public String attach(String name, byte[] content) {
        return tools.documentStore().attach(name, content);
    }

    /**
     * Saves a generated file or an asset and links it from the log.
     */
    public String attach(FilePart file) {
        return attach(file.fileName(), file.content());
    }

    /**
     * Reads a file of the folder {@code assets}, to upload it.
     */
    public FilePart asset(String name) {
        return tools.assetStore().read(name);
    }

    public FilePart file(String kind) {
        return file(Map.of(), kind);
    }

    /**
     * Makes a file to upload: png, jpeg, txt or pdf.
     */
    public FilePart file(Map<String, Object> options, String kind) {
        rejectUnknown("file", options, Set.of("width", "height", "text", "size"));
        String text = options.getOrDefault("text", "Generated by Flowrunner").toString();
        int size = intOption(options, "size", 0);
        return switch (kind) {
            case "png", "jpeg" -> FileGenerator.image(
                    kind, intOption(options, "width", 200), intOption(options, "height", 200), seededRandom());
            case "txt" -> FileGenerator.text(text, size);
            case "pdf" -> FileGenerator.pdf(text, size);
            default -> throw new IllegalArgumentException(
                    "Unknown kind of file '%s', use png, jpeg, txt or pdf".formatted(kind));
        };
    }

    public <T> T bean(Class<T> type) {
        return tools.applicationContext().getBean(type);
    }

    public String uuid() {
        return UUID.randomUUID().toString();
    }

    /**
     * Generator of fake names, addresses and so on, e.g. {@code fake.name().firstName()}. Its seed is logged: give it
     * back as parameter {@code seed} to get the same values again.
     */
    public Faker getFake() {
        if (faker == null) {
            faker = new Faker(seededRandom());
        }
        return faker;
    }

    private Random seededRandom() {
        if (random == null) {
            long seed = Optional.ofNullable(params.get("seed"))
                    .map(Long::parseLong)
                    .orElseGet(() -> ThreadLocalRandom.current().nextLong(1_000_000));
            FlowExecutionLogger.info("Fake data seed: %d".formatted(seed));
            random = new Random(seed);
        }
        return random;
    }

    public void info(Object message) {
        FlowExecutionLogger.info(String.valueOf(message));
    }

    public void success(Object message) {
        FlowExecutionLogger.success(String.valueOf(message));
    }

    public void warn(Object message) {
        FlowExecutionLogger.warn(String.valueOf(message));
    }

    public void json(Object value) {
        FlowExecutionLogger.json(tools.jsonMapper().writeValueAsString(plainValue(value)));
    }

    private Map<String, Object> view(Response response) {
        Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Header header : response.getHeaders()) {
            headers.putIfAbsent(header.getName(), header.getValue());
        }
        String raw = response.asString();
        Map<String, Object> view = new HashMap<>();
        view.put("status", response.statusCode());
        view.put("headers", headers);
        view.put("raw", raw);
        view.put("body", raw);
        if (StringUtils.containsIgnoreCase(response.contentType(), "json") && StringUtils.isNotBlank(raw)) {
            view.put("body", tools.jsonMapper().readValue(raw, Object.class));
        }
        return view;
    }

    private static Duration parse(String duration) {
        Matcher matcher = DURATION.matcher(duration.trim());
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Invalid duration '%s', use e.g. 500ms, 2s or 1m".formatted(duration));
        }
        long value = Long.parseLong(matcher.group(1));
        return switch (matcher.group(2)) {
            case "ms" -> Duration.ofMillis(value);
            case "s" -> Duration.ofSeconds(value);
            default -> Duration.ofMinutes(value);
        };
    }

    private static boolean isTrue(Object value) {
        return DefaultTypeTransformation.castToBoolean(value);
    }

    private static void rejectUnknown(String verb, Map<String, Object> options, Set<String> known) {
        Set<String> unknown = new TreeSet<>(options.keySet());
        unknown.removeAll(known);
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException(
                    "Unknown options %s of '%s', use %s".formatted(unknown, verb, new TreeSet<>(known)));
        }
    }

    private static int intOption(Map<String, Object> options, String name, int defaultValue) {
        return Integer.parseInt(options.getOrDefault(name, defaultValue).toString());
    }

    private static Map<String, Object> mapOption(Map<String, Object> options, String name) {
        Map<String, Object> values = new LinkedHashMap<>();
        if (options.get(name) instanceof Map<?, ?> map) {
            map.forEach((key, value) -> values.put(key.toString(), plainValue(value)));
        }
        return values;
    }

    private static Map<String, String> textOption(Map<String, Object> options, String name) {
        return text(mapOption(options, name));
    }

    private static Map<String, String> text(Map<String, Object> values) {
        Map<String, String> text = new LinkedHashMap<>();
        values.forEach((key, value) -> text.put(key, String.valueOf(value)));
        return text;
    }

    private static Object[] plain(Object[] values) {
        return Arrays.stream(values).map(ScriptRun::plainValue).toArray();
    }

    /**
     * Replaces interpolated Groovy strings by plain ones, at any depth.
     */
    private static Object plainValue(Object value) {
        return switch (value) {
            case null -> null;
            case Map<?, ?> map -> {
                Map<String, Object> copy = new LinkedHashMap<>();
                map.forEach((key, item) -> copy.put(key.toString(), plainValue(item)));
                yield copy;
            }
            case List<?> list -> list.stream().map(ScriptRun::plainValue).toList();
            case CharSequence text -> text.toString();
            default -> value;
        };
    }
}
