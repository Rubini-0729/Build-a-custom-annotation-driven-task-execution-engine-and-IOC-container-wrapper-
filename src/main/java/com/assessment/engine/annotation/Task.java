package com.assessment.engine.annotation;

import com.assessment.engine.model.TaskPriority;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares a method as an executable task discovered and run by {@code TaskExecutionEngine}.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Task {
    /** Unique logical name of the task. Defaults to the Java method name. */
    String name() default "";

    /** Human-readable description shown in execution reports. */
    String description() default "";

    /** Scheduling priority (lower order runs first when dependencies allow). */
    TaskPriority priority() default TaskPriority.NORMAL;

    /** Whether the task may execute asynchronously on a worker pool. */
    boolean async() default false;

    /** Maximum number of retry attempts after an initial failure (0 = no retries). */
    int retries() default 0;

    /** Initial delay in milliseconds before retrying a failed task (uses linear/exponential backoff). */
    long retryDelayMs() default 100L;

    /** Maximum execution time in milliseconds (0 = no timeout). */
    long timeoutMs() default 0L;

    /** Names of tasks that must succeed before this task is allowed to run. */
    String[] dependsOn() default {};

    /** When false, the task is discovered but skipped during batch execution. */
    boolean enabled() default true;
}
