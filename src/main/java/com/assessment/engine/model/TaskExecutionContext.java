package com.assessment.engine.model;

import java.time.Instant;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-execution context optionally injected as a parameter into {@code @Task}
 * or lifecycle hook methods. Allows downstream tasks to read shared attributes
 * produced by upstream dependencies.
 */
public class TaskExecutionContext {
    private final String taskName;
    private final String executionId;
    private final int attempt;
    private final Instant startTime;
    private final Map<String, Object> sharedAttributes;
    private final Map<String, TaskResult> completedResults;

    public TaskExecutionContext(String taskName,
                                String executionId,
                                int attempt,
                                Instant startTime,
                                Map<String, Object> sharedAttributes,
                                Map<String, TaskResult> completedResults) {
        this.taskName = taskName;
        this.executionId = executionId;
        this.attempt = attempt;
        this.startTime = startTime;
        this.sharedAttributes = sharedAttributes != null ? sharedAttributes : new ConcurrentHashMap<>();
        this.completedResults = completedResults != null ? completedResults : Collections.emptyMap();
    }

    public String getTaskName() {
        return taskName;
    }

    public String getExecutionId() {
        return executionId;
    }

    public int getAttempt() {
        return attempt;
    }

    public Instant getStartTime() {
        return startTime;
    }

    public void putAttribute(String key, Object value) {
        sharedAttributes.put(key, value);
    }

    public Object getAttribute(String key) {
        return sharedAttributes.get(key);
    }

    @SuppressWarnings("unchecked")
    public <T> T getAttribute(String key, Class<T> type) {
        Object value = sharedAttributes.get(key);
        if (value == null) {
            return null;
        }
        return type.cast(value);
    }

    public Map<String, Object> getSharedAttributesView() {
        return Collections.unmodifiableMap(sharedAttributes);
    }

    public TaskResult getDependencyResult(String dependencyTaskName) {
        return completedResults.get(dependencyTaskName);
    }
}
