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

import groovy.lang.Binding;
import groovy.lang.GroovyRuntimeException;
import groovy.lang.GroovyShell;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.codehaus.groovy.control.CompilationFailedException;
import org.codehaus.groovy.control.CompilerConfiguration;
import org.codehaus.groovy.control.customizers.ImportCustomizer;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Turns the source of a flow script into a flow. The body is compiled but not run.
 */
@Component
@RequiredArgsConstructor
public class ScriptCompiler {

    private static final Pattern TYPE = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    private final ScriptTools tools;
    private final JsonMapper jsonMapper;

    public ScriptedFlow compile(String source) {
        if (StringUtils.isBlank(source)) {
            throw new InvalidScriptException(List.of("The script is empty"));
        }
        FlowScript script = evaluate(source);
        if (script.getBody() == null) {
            throw new InvalidScriptException(List.of("A script must call flow(...) { }"));
        }
        return new ScriptedFlow(metadata(script.getMetadata()), script.getBody(), tools);
    }

    private FlowScript evaluate(String source) {
        ImportCustomizer imports = new ImportCustomizer();
        imports.addStaticStars(HttpMethods.class.getName());
        CompilerConfiguration configuration = new CompilerConfiguration();
        configuration.setScriptBaseClass(FlowScript.class.getName());
        configuration.addCompilationCustomizers(imports);
        try {
            GroovyShell shell = new GroovyShell(getClass().getClassLoader(), new Binding(), configuration);
            FlowScript script = (FlowScript) shell.parse(source, "FlowScript.groovy");
            script.run();
            return script;
        } catch (CompilationFailedException | GroovyRuntimeException e) {
            throw new InvalidScriptException(List.of("Invalid script: " + e.getMessage()));
        }
    }

    private ScriptMetadata metadata(Map<String, Object> arguments) {
        List<String> errors = new ArrayList<>();
        Set<String> unknown = new TreeSet<>(arguments.keySet());
        unknown.removeAll(ScriptMetadata.KEYS);
        unknown.forEach(key -> errors.add("Unknown flow argument '%s'".formatted(key)));
        if (!TYPE.matcher(String.valueOf(arguments.get("type"))).matches() || arguments.get("type") == null) {
            errors.add("The flow argument 'type' must be lower-case words separated by dashes");
        }
        Map<String, Object> known = new LinkedHashMap<>(arguments);
        known.keySet().retainAll(ScriptMetadata.KEYS);
        try {
            ScriptMetadata metadata = jsonMapper.convertValue(known, ScriptMetadata.class);
            Pattern.compile(metadata.supports());
            if (errors.isEmpty()) {
                return metadata;
            }
        } catch (PatternSyntaxException e) {
            errors.add("The flow argument 'supports' is not a valid pattern: " + e.getDescription());
        } catch (JacksonException e) {
            errors.add("Invalid flow arguments: " + e.getOriginalMessage());
        }
        throw new InvalidScriptException(errors);
    }
}
