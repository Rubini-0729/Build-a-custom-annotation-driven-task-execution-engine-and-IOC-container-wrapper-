package com.assessment.engine.spring;

import com.assessment.engine.ioc.ContainerWrapper;
import com.assessment.engine.ioc.IoCException;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Spring IoC / DI adapter implementing {@link ContainerWrapper}.
 *
 * <p>Wraps Spring's {@link AnnotationConfigApplicationContext} behind the same unified
 * contract used by {@link com.assessment.engine.ioc.CustomIoCContainer}, allowing the
 * {@link com.assessment.engine.core.TaskExecutionEngine} to remain completely container-agnostic.</p>
 */
public class SpringContainerWrapper implements ContainerWrapper {

    private final AnnotationConfigApplicationContext context;
    private final boolean ownsContext;

    /**
     * Wraps an existing Spring {@link AnnotationConfigApplicationContext}.
     */
    public SpringContainerWrapper(AnnotationConfigApplicationContext context) {
        if (context == null) {
            throw new IoCException("Spring ApplicationContext must not be null");
        }
        this.context = context;
        this.ownsContext = false;
    }

    /**
     * Creates and refreshes a new {@link AnnotationConfigApplicationContext}
     * from the provided {@code @Configuration} / component classes.
     */
    public SpringContainerWrapper(Class<?>... configClasses) {
        this.context = new AnnotationConfigApplicationContext(configClasses);
        this.ownsContext = true;
    }

    /** Exposes the underlying Spring context when direct Spring APIs are needed. */
    public AnnotationConfigApplicationContext getApplicationContext() {
        return context;
    }

    @Override
    public <T> T getBean(Class<T> type) {
        try {
            return context.getBean(type);
        } catch (BeansException e) {
            throw new IoCException("Failed to resolve bean of type " + type.getName() + " from Spring context", e);
        }
    }

    @Override
    public <T> T getBean(String name, Class<T> type) {
        try {
            return context.getBean(name, type);
        } catch (BeansException e) {
            throw new IoCException("Failed to resolve bean '" + name + "' of type " + type.getName()
                    + " from Spring context", e);
        }
    }

    @Override
    public <T> Map<String, T> getBeansOfType(Class<T> type) {
        return context.getBeansOfType(type);
    }

    @Override
    public Map<String, Object> getBeansWithAnnotation(Class<? extends Annotation> annotationType) {
        return context.getBeansWithAnnotation(annotationType);
    }

    @Override
    public void registerBean(Class<?> beanClass) {
        if (beanClass == null) {
            throw new IoCException("Cannot register null bean class");
        }
        context.registerBean(beanClass);
    }

    @Override
    public void registerSingleton(String name, Object instance) {
        if (name == null || name.isBlank() || instance == null) {
            throw new IoCException("Singleton name and instance must be non-null/non-blank");
        }
        ConfigurableListableBeanFactory beanFactory = context.getBeanFactory();
        beanFactory.registerSingleton(name, instance);
    }

    @Override
    public boolean containsBean(String name) {
        return context.containsBean(name);
    }

    @Override
    public Set<String> getBeanNames() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(context.getBeanDefinitionNames())));
    }

    @Override
    public List<String> getBeanDefinitionsSummary() {
        List<String> summary = new ArrayList<>();
        String[] names = context.getBeanDefinitionNames();
        Arrays.sort(names);
        for (String name : names) {
            Class<?> type = context.getType(name);
            summary.add(String.format("SpringBean{name='%s', type=%s}",
                    name, type != null ? type.getSimpleName() : "unknown"));
        }
        return summary;
    }

    @Override
    public String getContainerType() {
        return "SpringContainerWrapper (AnnotationConfigApplicationContext)";
    }

    @Override
    public void close() {
        if (ownsContext && context.isActive()) {
            context.close();
        }
    }
}
