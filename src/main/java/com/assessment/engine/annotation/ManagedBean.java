package com.assessment.engine.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Registers a class with the custom Core Java IoC container.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ManagedBean {
    /** Optional explicit bean name. Defaults to decapitalized simple class name. */
    String value() default "";

    /** Bean lifecycle scope. Defaults to {@link BeanScope#SINGLETON}. */
    BeanScope scope() default BeanScope.SINGLETON;
}
