package com.assessment.engine.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a class as a container-managed component that declares executable {@link Task} methods.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface TaskComponent {
    /** Optional explicit bean name. Defaults to decapitalized simple class name. */
    String value() default "";

    /** Logical group label used for filtering task execution. */
    String group() default "default";
}
