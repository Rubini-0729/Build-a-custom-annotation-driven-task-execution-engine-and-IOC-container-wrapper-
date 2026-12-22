package com.assessment.engine.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable summary of a single task execution.
 */
public final class TaskResult {
    private final String taskName;
    private final String group;
    private final TaskStatus status;
    private final Object returnValue;
    private final Throwable error;
    private final long durationMs;
    private final int attempts;
    private final String threadName;
    private final Instant finishedAt;

    public TaskResult(String taskName,
                      String group,
                      TaskStatus status,
                      Object returnValue,
                      Throwable error,
                      long durationMs,
                      int attempts,
                      String threadName,
                      Instant finishedAt) {
        this.taskName = Objects.requireNonNull(taskName, "taskName must not be null");
        this.group = group != null ? group : "default";
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.returnValue = returnValue;
        this.error = error;
        this.durationMs = durationMs;
        this.attempts = attempts;
        this.threadName = threadName != null ? threadName : Thread.currentThread().getName();
        this.finishedAt = finishedAt != null ? finishedAt : Instant.now();
    }

    public String getTaskName() {
        return taskName;
    }

    public String getGroup() {
        return group;
    }

    public TaskStatus getStatus() {
        return status;
    }

    public Object getReturnValue() {
        return returnValue;
    }

    public Throwable getError() {
        return error;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public int getAttempts() {
        return attempts;
    }

    public String getThreadName() {
        return threadName;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public boolean isSuccess() {
        return status == TaskStatus.SUCCESS;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("TaskResult{task='%s', group='%s', status=%s, attempts=%d, duration=%dms, thread='%s'",
                taskName, group, status, attempts, durationMs, threadName));
        if (returnValue != null) {
            sb.append(", value=").append(returnValue);
        }
        if (error != null) {
            sb.append(", error=").append(error.getClass().getSimpleName()).append(": ").append(error.getMessage());
        }
        sb.append('}');
        return sb.toString();
    }
}
