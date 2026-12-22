package com.assessment.engine.ioc;

/**
 * Runtime exception thrown for IoC container registration, resolution,
 * circular dependency, or lifecycle errors.
 */
public class IoCException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public IoCException(String message) {
        super(message);
    }

    public IoCException(String message, Throwable cause) {
        super(message, cause);
    }
}
