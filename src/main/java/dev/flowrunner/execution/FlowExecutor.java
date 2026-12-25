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
import dev.flowrunner.handlers.FlowRunnerRegistry;
import dev.flowrunner.logger.FlowExecutionLogger;
import dev.flowrunner.logger.SecretMasker;
import dev.flowrunner.properties.ExecutionProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Runs flows on their own thread, streaming what they log.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FlowExecutor {

    public static final String RUN_ALL = "run-all-flows";

    private final FlowRunnerRegistry flowRegistry;
    private final FlowExecutionRegistry executionRegistry;
    private final SessionManager sessionManager;
    private final PreconditionEvaluator preconditionEvaluator;
    private final ExecutionProperties executionProperties;
    private final ApplicationEventPublisher eventPublisher;
    private final SecretMasker secretMasker;

    public FlowExecution start(String type, DimensionPath path, Map<String, String> parameters) {
        return start(flowRegistry.get(type), path, parameters);
    }

    public FlowExecution start(FlowRunnerHandler handler, DimensionPath path, Map<String, String> parameters) {
        return launch(handler.type(), path, execution -> runFlow(handler, path, parameters));
    }

    /**
     * Runs every flow supporting the path one after the other, except the manual ones.
     */
    public FlowExecution startAll(DimensionPath path) {
        List<FlowRunnerHandler> handlers = flowRegistry.findAll().stream()
                .filter(handler -> !handler.manual())
                .filter(handler -> FlowSupport.isSupported(handler, path))
                .toList();
        return launch(RUN_ALL, path, execution -> {
            for (FlowRunnerHandler handler : handlers) {
                if (execution.isCancelled()) {
                    break;
                }
                FlowExecutionLogger.forceSection("Executing Flow: " + handler.friendlyName());
                runFlow(handler, path, Map.of());
                FlowExecutionLogger.forceEndSection();
            }
        });
    }

    /**
     * Runs a task on its own thread, with a logger, a final summary and clean thread state.
     */
    public FlowExecution launch(String type, DimensionPath path, Consumer<FlowExecution> task) {
        path.requireEnabled();
        FlowExecution execution = new FlowExecution(type, path);
        execution.getLogger().setMasker(secretMasker);
        execution.start(() -> {
            FlowExecutionLogger.setLogger(execution.getLogger());
            path.instances().forEach(instance -> execution.getLogger().hideSensitive(instance.getMetadata()));
            try {
                task.accept(execution);
            } catch (Throwable e) {
                logFailure(e);
            } finally {
                complete(execution);
            }
        });
        executionRegistry.add(execution);
        return execution;
    }

    /**
     * Runs a flow on the current thread, which must have a logger. Failures are logged, never thrown.
     */
    public FlowStatus runFlow(FlowRunnerHandler handler, DimensionPath path, Map<String, String> parameters) {
        FlowExecutionLogger.Logger logger = FlowExecutionLogger.getLogger();
        logger.hideSensitive(parameters);
        long start = System.nanoTime();
        boolean failedBefore = logger.isFailed();
        boolean skippedBefore = logger.isSkipped();
        logger.setFailed(false);
        logger.setSkipped(false);
        try (ExecutionWatchdog _ = new ExecutionWatchdog(logger, executionProperties.timeout())) {
            execute(handler, path, parameters);
            // The flow may have swallowed the interruption and returned as if nothing happened
            logger.checkNotCancelled();
        } catch (Throwable e) {
            logFailure(e);
        } finally {
            // A cancellation that arrived too late to stop this flow must not stop the next one
            logger.acknowledgeCancellation();
            Thread.interrupted();
            ExecutionContext.clear();
        }
        FlowStatus status = statusOf(logger);
        logger.setFailed(failedBefore || logger.isFailed());
        logger.setSkipped(skippedBefore || logger.isSkipped());
        eventPublisher.publishEvent(new FlowCompletedEvent(
                handler.type(), handler.friendlyName(), path, status, Duration.ofNanos(System.nanoTime() - start)));
        return status;
    }

    private void execute(FlowRunnerHandler handler, DimensionPath path, Map<String, String> parameters) {
        FlowExecutionLogger.info("Executing Flow Handler: " + handler.friendlyName());
        List<String> obstacles = FlowSupport.findObstacles(handler, path);
        if (!obstacles.isEmpty()) {
            throw new IllegalArgumentException(String.join("; ", obstacles));
        }
        if (StringUtils.isNotBlank(handler.description())) {
            FlowExecutionLogger.section("Flow Description");
            FlowExecutionLogger.info(handler.description());
            FlowExecutionLogger.endSection();
        }
        sessionManager.open(path, parameters, modeOf(handler));
        if (handler.authenticated()) {
            sessionManager.join();
        }
        if (preconditionEvaluator.evaluate(handler, parameters)) {
            handler.run(parameters);
        }
    }

    private SessionMode modeOf(FlowRunnerHandler handler) {
        if (handler.isolated()) {
            return SessionMode.ISOLATED;
        }
        if (handler.incognito()) {
            return SessionMode.INCOGNITO;
        }
        return SessionMode.SHARED;
    }

    private void complete(FlowExecution execution) {
        FlowExecutionLogger.Logger logger = execution.getLogger();
        logger.acknowledgeCancellation();
        FlowStatus status = statusOf(logger);
        if (execution.isCancelled()) {
            status = FlowStatus.CANCELLED;
        }
        FlowExecutionLogger.forceEndSection();
        FlowExecutionLogger.section("Execution Summary");
        switch (status) {
            case CANCELLED -> FlowExecutionLogger.summaryError("Execution cancelled.");
            case FAILED -> FlowExecutionLogger.summaryError("Execution completed with errors.");
            case SKIPPED -> FlowExecutionLogger.warn("Execution completed, with flows skipped.");
            default -> FlowExecutionLogger.success("Execution completed successfully.");
        }
        FlowExecutionLogger.info("Total executed requests: %d".formatted(logger.getTotalRequests()));
        FlowExecutionLogger.endSection();
        execution.finish(status);
        FlowExecutionLogger.complete();
        ExecutionContext.clear();
        FlowExecutionLogger.clear();
    }

    private static FlowStatus statusOf(FlowExecutionLogger.Logger logger) {
        if (logger.isFailed()) {
            return FlowStatus.FAILED;
        }
        if (logger.isSkipped()) {
            return FlowStatus.SKIPPED;
        }
        return FlowStatus.SUCCEEDED;
    }

    /**
     * Logs the failure inside the section it happened in, once the cancellation that may have caused it is lifted.
     */
    private void logFailure(Throwable failure) {
        String cancelReason = FlowExecutionLogger.getLogger().acknowledgeCancellation();
        Thread.interrupted();
        FlowExecutionLogger.enableLogging();
        if (cancelReason != null) {
            FlowExecutionLogger.error(cancelReason);
        } else {
            log.debug("Flow failed", failure);
            FlowExecutionLogger.error("%s: %s".formatted(failure.getClass().getSimpleName(), failure.getMessage()));
        }
        FlowExecutionLogger.endSection();
    }
}
