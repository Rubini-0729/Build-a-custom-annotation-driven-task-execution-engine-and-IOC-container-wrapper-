package com.assessment.engine.core;

/**
 * Exception thrown when task discovery, dependency graph validation,
 * or task execution setup fails.
 */
public class TaskEngineException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public TaskEngineException(String message) {
        super(message);
    }

    public TaskEngineException(String message, Throwable cause) {
        super(message, cause);
    }
}
