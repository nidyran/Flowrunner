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
package dev.flowrunner.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

@ConfigurationProperties(prefix = "flowrunner.flow")
public record FlowProperties(
        @DefaultValue List<FlowDimension> dimensions, @DefaultValue List<FlowDimensionInstance> configuration) {

    /**
     * Flows read the configuration while it can be replaced, see {@link #replaceConfiguration}.
     */
    public FlowProperties {
        configuration = new CopyOnWriteArrayList<>(configuration);
    }

    /**
     * Flows starting meanwhile find either the former instances or the new ones, never none.
     */
    public synchronized void replaceConfiguration(List<FlowDimensionInstance> instances) {
        int former = configuration.size();
        configuration.addAll(instances);
        configuration.subList(0, former).clear();
    }
}
