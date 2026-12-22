package com.assessment.engine.core;

import com.assessment.engine.model.TaskDefinition;
import com.assessment.engine.model.TaskResult;

/**
 * Observer callback interface for task lifecycle telemetry.
 */
public interface TaskExecutionListener {
    default void onTaskStarted(TaskDefinition task, int attempt) {}
    default void onTaskRetrying(TaskDefinition task, int failedAttempt, Throwable error, long delayMs) {}
    default void onTaskCompleted(TaskDefinition task, TaskResult result) {}
    default void onTaskSkipped(TaskDefinition task, String reason) {}
}
