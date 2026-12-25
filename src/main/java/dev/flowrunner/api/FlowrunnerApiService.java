/*
 * MIT License
 *
 * Copyright (c) 2026 Flowrunner Contributors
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
 */
package dev.flowrunner.api;

import dev.flowrunner.handlers.FlowRunnerRegistry;
import dev.flowrunner.properties.FlowProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
public class FlowrunnerApiService {
    private final FlowProperties flowProperties;
    private final FlowRunnerRegistry flowRunnerRegistry;
    private final ConfigurationMasker configurationMasker;

    public FlowProperties getConfiguration() {
        return configurationMasker.mask(flowProperties);
    }

    public List<Map<String, Object>> getAvailableHandlers() {
        return flowRunnerRegistry.findAll().stream()
                .map(handler -> {
                    Map<String, Object> handlerInfo = new LinkedHashMap<>();
                    handlerInfo.put("type", handler.type());
                    handlerInfo.put("name", handler.getClass().getName());
                    handlerInfo.put("friendlyName", handler.friendlyName());
                    handlerInfo.put("module", handler.module());
                    handlerInfo.put("description", handler.description());
                    handlerInfo.put("manual", handler.manual());
                    handlerInfo.put("sinceVersion", handler.sinceVersion());
                    handlerInfo.put("untilVersion", handler.untilVersion());
                    handlerInfo.put("tags", handler.tags());
                    handlerInfo.put("supportedParameters", handler.getSupportedParameters());
                    handlerInfo.put("supportedDimensionsPattern", handler.supportedDimensionsPattern());
                    return handlerInfo;
                })
                .toList();
    }
}
