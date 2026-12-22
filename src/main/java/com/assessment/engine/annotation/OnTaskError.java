package com.assessment.engine.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Lifecycle hook executed when a {@link Task} fails after exhausting retries (or times out).
 * May accept {@code (TaskExecutionContext, Throwable)}, {@code (Throwable)}, or no parameters.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface OnTaskError {
    String task() default "";
}
