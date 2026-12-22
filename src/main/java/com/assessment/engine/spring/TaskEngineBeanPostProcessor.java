package com.assessment.engine.spring;

import com.assessment.engine.annotation.TaskComponent;
import com.assessment.engine.core.TaskRegistry;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;

/**
 * Spring {@link BeanPostProcessor} that automatically discovers every initialized
 * Spring bean annotated with {@link TaskComponent} and registers its {@code @Task}
 * methods into the shared {@link TaskRegistry}.
 */
public class TaskEngineBeanPostProcessor implements BeanPostProcessor {

    private final TaskRegistry taskRegistry;

    public TaskEngineBeanPostProcessor(TaskRegistry taskRegistry) {
        this.taskRegistry = taskRegistry;
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        Class<?> targetClass = bean.getClass();
        if (targetClass.getName().contains("$$") && targetClass.getSuperclass() != null) {
            targetClass = targetClass.getSuperclass();
        }
        if (targetClass.isAnnotationPresent(TaskComponent.class)) {
            taskRegistry.registerComponentBean(bean);
        }
        return bean;
    }
}
