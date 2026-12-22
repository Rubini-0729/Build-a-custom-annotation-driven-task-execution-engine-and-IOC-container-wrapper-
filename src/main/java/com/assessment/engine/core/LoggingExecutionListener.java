package com.assessment.engine.core;

import com.assessment.engine.model.TaskDefinition;
import com.assessment.engine.model.TaskResult;

/**
 * Default console-logging implementation of {@link TaskExecutionListener}.
 */
public class LoggingExecutionListener implements TaskExecutionListener {

    @Override
    public void onTaskStarted(TaskDefinition task, int attempt) {
        System.out.printf("  [START]   task='%s' group='%s' priority=%s attempt=%d thread='%s'%n",
                task.getName(), task.getGroup(), task.getPriority(), attempt, Thread.currentThread().getName());
    }

    @Override
    public void onTaskRetrying(TaskDefinition task, int failedAttempt, Throwable error, long delayMs) {
        System.out.printf("  [RETRY]   task='%s' attempt=%d failed (%s: %s); retrying in %dms%n",
                task.getName(), failedAttempt, error.getClass().getSimpleName(), error.getMessage(), delayMs);
    }

    @Override
    public void onTaskCompleted(TaskDefinition task, TaskResult result) {
        String icon = result.isSuccess() ? "SUCCESS" : result.getStatus().name();
        System.out.printf("  [%-7s] task='%s' duration=%dms attempts=%d%s%n",
                icon, task.getName(), result.getDurationMs(), result.getAttempts(),
                result.getReturnValue() != null ? " value=" + result.getReturnValue() : "");
    }

    @Override
    public void onTaskSkipped(TaskDefinition task, String reason) {
        System.out.printf("  [SKIP]    task='%s' reason='%s'%n", task.getName(), reason);
    }
}
