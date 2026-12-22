package com.assessment.engine.annotation;

/**
 * Defines lifecycle scope for beans managed by {@link com.assessment.engine.ioc.CustomIoCContainer}.
 */
public enum BeanScope {
    /** A single shared instance per container (default). */
    SINGLETON,
    /** A fresh instance created on every {@code getBean} lookup. */
    PROTOTYPE
}
