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

import org.apache.commons.lang3.StringUtils;

import java.util.Map;
import java.util.Set;

/**
 * Arguments of the {@code flow(...)} call of a script.
 *
 * @param supports pattern of the dimension paths the flow runs on, see
 *                 {@link dev.flowrunner.handlers.FlowRunnerHandler#supportedDimensionsPattern()}
 */
public record ScriptMetadata(
        String type,
        String name,
        String module,
        String description,
        String supports,
        Map<String, ScriptParameter> params,
        Boolean manual,
        Boolean authenticated,
        Boolean incognito,
        Boolean isolated,
        Integer sinceVersion,
        Integer untilVersion,
        Set<String> tags) {

    static final Set<String> KEYS = Set.of(
            "type", "name", "module", "description", "supports", "params", "manual", "authenticated", "incognito",
            "isolated", "sinceVersion", "untilVersion", "tags");

    public ScriptMetadata {
        name = StringUtils.defaultIfBlank(name, type);
        module = StringUtils.defaultIfBlank(module, "Scripts");
        description = StringUtils.defaultString(description);
        supports = StringUtils.defaultIfBlank(supports, ".*");
        if (params == null) {
            params = Map.of();
        }
        manual = Boolean.TRUE.equals(manual);
        authenticated = !Boolean.FALSE.equals(authenticated);
        incognito = Boolean.TRUE.equals(incognito);
        isolated = Boolean.TRUE.equals(isolated);
        if (sinceVersion == null) {
            sinceVersion = 0;
        }
        if (untilVersion == null) {
            untilVersion = Integer.MAX_VALUE;
        }
        if (tags == null) {
            tags = Set.of();
        }
    }
}
