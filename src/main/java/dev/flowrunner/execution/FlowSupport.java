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
package dev.flowrunner.execution;

import dev.flowrunner.handlers.FlowRunnerHandler;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Decides whether a flow can run on a dimension path.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class FlowSupport {

    public static boolean isSupported(FlowRunnerHandler handler, DimensionPath path) {
        return findObstacles(handler, path).isEmpty();
    }

    /**
     * Every reason why the flow can't run on the path.
     */
    public static List<String> findObstacles(FlowRunnerHandler handler, DimensionPath path) {
        List<String> obstacles = new ArrayList<>();
        if (!path.matches(handler.supportedDimensionsPattern())) {
            obstacles.add("Flow '%s' doesn't support '%s'".formatted(handler.type(), path));
        }
        Optional<Integer> version = path.version();
        if (version.isPresent() && version.get() < handler.sinceVersion()) {
            obstacles.add("Flow '%s' requires version %d or later, but '%s' is version %d"
                    .formatted(handler.type(), handler.sinceVersion(), path, version.get()));
        }
        if (version.isPresent() && version.get() >= handler.untilVersion()) {
            obstacles.add("Flow '%s' is only supported before version %d, but '%s' is version %d"
                    .formatted(handler.type(), handler.untilVersion(), path, version.get()));
        }
        Set<String> missingTags = new TreeSet<>(handler.tags());
        missingTags.removeAll(path.tags());
        if (!missingTags.isEmpty()) {
            obstacles.add("Flow '%s' requires the tags %s, missing on '%s'"
                    .formatted(handler.type(), missingTags, path));
        }
        return obstacles;
    }
}
