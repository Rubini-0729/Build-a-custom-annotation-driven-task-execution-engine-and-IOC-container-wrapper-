package com.assessment.engine.ioc;

import com.assessment.engine.annotation.BeanScope;

import java.util.Objects;

/**
 * Metadata record describing a bean registered in {@link CustomIoCContainer}.
 */
public class BeanDefinition {
    private final String beanName;
    private final Class<?> beanClass;
    private final BeanScope scope;
    private final String qualifier;
    private volatile Object singletonInstance;

    public BeanDefinition(String beanName, Class<?> beanClass, BeanScope scope, String qualifier) {
        this.beanName = Objects.requireNonNull(beanName, "beanName must not be null");
        this.beanClass = Objects.requireNonNull(beanClass, "beanClass must not be null");
        this.scope = scope != null ? scope : BeanScope.SINGLETON;
        this.qualifier = qualifier;
    }

    public String getBeanName() {
        return beanName;
    }

    public Class<?> getBeanClass() {
        return beanClass;
    }

    public BeanScope getScope() {
        return scope;
    }

    public String getQualifier() {
        return qualifier;
    }

    public Object getSingletonInstance() {
        return singletonInstance;
    }

    public void setSingletonInstance(Object singletonInstance) {
        this.singletonInstance = singletonInstance;
    }

    public boolean isSingleton() {
        return scope == BeanScope.SINGLETON;
    }

    @Override
    public String toString() {
        return String.format("BeanDefinition{name='%s', type=%s, scope=%s, qualifier='%s'}",
                beanName, beanClass.getSimpleName(), scope, qualifier);
    }
}
