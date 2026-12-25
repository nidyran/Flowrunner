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
import dev.flowrunner.handlers.Precondition;
import dev.flowrunner.logger.FlowExecutionLogger;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Applies the preconditions of a flow. The flow then starts from the session it had before them, except for the
 * changes of those that {@link Precondition#preparesFlowState() prepare its state}.
 */
@Component
public class PreconditionEvaluator {

    /**
     * @return whether the flow should run
     */
    public boolean evaluate(FlowRunnerHandler handler, Map<String, String> parameters) {
        Map<String, String> preconditionParameters = new HashMap<>(parameters);
        preconditionParameters.putAll(handler.preconditionParameters());
        for (Precondition precondition : handler.preconditions()) {
            if (isSupported(precondition) && !apply(precondition, handler, preconditionParameters)) {
                return false;
            }
        }
        return true;
    }

    private boolean isSupported(Precondition precondition) {
        Optional<Integer> version = ExecutionContext.current().getPath().version();
        boolean supported = version.isEmpty()
                || version.get() >= precondition.sinceVersion() && version.get() < precondition.untilVersion();
        if (!supported) {
            FlowExecutionLogger.info("Precondition '%s' doesn't support version %d, ignoring it"
                    .formatted(precondition.friendlyName(), version.get()));
        }
        return supported;
    }

    private boolean apply(Precondition precondition, FlowRunnerHandler handler, Map<String, String> parameters) {
        ExecutionContext context = ExecutionContext.current();
        ExecutionState flowState = context.getState();
        if (!precondition.preparesFlowState()) {
            context.setState(flowState.duplicate());
        }
        FlowExecutionLogger.section("Checking precondition '%s'".formatted(precondition.friendlyName()));
        if (StringUtils.isNotBlank(precondition.description())) {
            FlowExecutionLogger.info(precondition.description());
        }
        try {
            if (isMet(precondition, parameters, flowState.getPath().isBrave())) {
                return true;
            }
            return onNotMet(precondition, handler, "is not met");
        } catch (Exception | AssertionError e) {
            return onNotMet(precondition, handler, "failed (%s)".formatted(e.getMessage()));
        } finally {
            context.setState(flowState);
            FlowExecutionLogger.endSection();
        }
    }

    private boolean isMet(Precondition precondition, Map<String, String> parameters, boolean brave) {
        if (precondition.isMet(parameters)) {
            return true;
        }
        if (precondition.requiresBraveMode() && !brave) {
            FlowExecutionLogger.warn("Not adjusting the target system: the path isn't marked as brave");
            return false;
        }
        precondition.adjust(parameters);
        return precondition.isMet(parameters);
    }

    private boolean onNotMet(Precondition precondition, FlowRunnerHandler handler, String outcome) {
        String message = "Precondition '%s' %s, ".formatted(precondition.friendlyName(), outcome);
        if (precondition.skipsFlowWhenNotMet()) {
            FlowExecutionLogger.skip(message + "skipping '%s'".formatted(handler.friendlyName()));
            return false;
        }
        FlowExecutionLogger.warn(message + "running '%s' anyway".formatted(handler.friendlyName()));
        return true;
    }
}
