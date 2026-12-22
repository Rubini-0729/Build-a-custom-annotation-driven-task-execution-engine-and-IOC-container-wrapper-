package com.assessment.engine.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a constructor, field, or setter method for dependency injection
 * in {@link com.assessment.engine.ioc.CustomIoCContainer}.
 */
@Target({ElementType.CONSTRUCTOR, ElementType.FIELD, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface Inject {
    /** When true, missing dependencies cause an {@code IoCException}. */
    boolean required() default true;
}
