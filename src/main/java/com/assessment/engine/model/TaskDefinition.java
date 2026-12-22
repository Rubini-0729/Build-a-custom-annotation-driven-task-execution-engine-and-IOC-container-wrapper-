package com.assessment.engine.model;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Immutable metadata describing a discovered {@code @Task} method and its lifecycle hooks.
 */
public final class TaskDefinition {
    private final String name;
    private final String description;
    private final String group;
    private final TaskPriority priority;
    private final boolean async;
    private final int retries;
    private final long retryDelayMs;
    private final long timeoutMs;
    private final List<String> dependencies;
    private final boolean enabled;
    private final Object beanInstance;
    private final Method method;
    private final List<Method> beforeHooks;
    private final List<Method> afterHooks;
    private final List<Method> errorHooks;

    public TaskDefinition(String name,
                          String description,
                          String group,
                          TaskPriority priority,
                          boolean async,
                          int retries,
                          long retryDelayMs,
                          long timeoutMs,
                          List<String> dependencies,
                          boolean enabled,
                          Object beanInstance,
                          Method method,
                          List<Method> beforeHooks,
                          List<Method> afterHooks,
                          List<Method> errorHooks) {
        this.name = Objects.requireNonNull(name, "name must not be null");
        this.description = description != null ? description : "";
        this.group = group != null ? group : "default";
        this.priority = priority != null ? priority : TaskPriority.NORMAL;
        this.async = async;
        this.retries = Math.max(0, retries);
        this.retryDelayMs = Math.max(0L, retryDelayMs);
        this.timeoutMs = Math.max(0L, timeoutMs);
        this.dependencies = dependencies != null ? List.copyOf(dependencies) : Collections.emptyList();
        this.enabled = enabled;
        this.beanInstance = Objects.requireNonNull(beanInstance, "beanInstance must not be null");
        this.method = Objects.requireNonNull(method, "method must not be null");
        this.beforeHooks = beforeHooks != null ? List.copyOf(beforeHooks) : Collections.emptyList();
        this.afterHooks = afterHooks != null ? List.copyOf(afterHooks) : Collections.emptyList();
        this.errorHooks = errorHooks != null ? List.copyOf(errorHooks) : Collections.emptyList();
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getGroup() {
        return group;
    }

    public TaskPriority getPriority() {
        return priority;
    }

    public boolean isAsync() {
        return async;
    }

    public int getRetries() {
        return retries;
    }

    public long getRetryDelayMs() {
        return retryDelayMs;
    }

    public long getTimeoutMs() {
        return timeoutMs;
    }

    public List<String> getDependencies() {
        return dependencies;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Object getBeanInstance() {
        return beanInstance;
    }

    public Method getMethod() {
        return method;
    }

    public List<Method> getBeforeHooks() {
        return beforeHooks;
    }

    public List<Method> getAfterHooks() {
        return afterHooks;
    }

    public List<Method> getErrorHooks() {
        return errorHooks;
    }

    @Override
    public String toString() {
        return String.format("TaskDefinition{name='%s', group='%s', priority=%s, async=%s, retries=%d, timeoutMs=%d, deps=%s, enabled=%s}",
                name, group, priority, async, retries, timeoutMs, dependencies, enabled);
    }
}
