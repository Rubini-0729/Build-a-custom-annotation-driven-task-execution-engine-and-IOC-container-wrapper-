package com.assessment.engine.ioc;

import java.io.Closeable;
import java.lang.annotation.Annotation;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Unified IoC container wrapper abstraction implemented by both:
 * <ul>
 *     <li>{@link CustomIoCContainer} (pure Core Java reflection-based DI container)</li>
 *     <li>{@code SpringContainerWrapper} (Spring {@code ApplicationContext} adapter)</li>
 * </ul>
 * This decouples the task execution engine from any specific IoC implementation.
 */
public interface ContainerWrapper extends Closeable {

    /** Look up a single bean by required type. */
    <T> T getBean(Class<T> type);

    /** Look up a bean by name and verify it matches the requested type. */
    <T> T getBean(String name, Class<T> type);

    /** Return all beans assignable to the given type, keyed by bean name. */
    <T> Map<String, T> getBeansOfType(Class<T> type);

    /** Return all beans whose class is annotated with the specified annotation, keyed by bean name. */
    Map<String, Object> getBeansWithAnnotation(Class<? extends Annotation> annotationType);

    /** Programmatically register a class for container management. */
    void registerBean(Class<?> beanClass);

    /** Programmatically register an already-constructed singleton instance. */
    void registerSingleton(String name, Object instance);

    /** Check whether a bean with the given name exists in the container. */
    boolean containsBean(String name);

    /** Return all registered bean names. */
    Set<String> getBeanNames();

    /** Return a human-readable list of bean diagnostic descriptions. */
    List<String> getBeanDefinitionsSummary();

    /** Return the name of the underlying container implementation. */
    String getContainerType();

    /** Close the container and invoke destroy callbacks. */
    @Override
    void close();
}
