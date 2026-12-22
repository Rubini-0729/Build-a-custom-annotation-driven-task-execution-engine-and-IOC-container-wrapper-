package com.assessment.engine.model;

/**
 * Lifecycle states produced by the task execution engine.
 */
public enum TaskStatus {
    PENDING,
    RUNNING,
    RETRYING,
    SUCCESS,
    FAILED,
    TIMED_OUT,
    SKIPPED
}
