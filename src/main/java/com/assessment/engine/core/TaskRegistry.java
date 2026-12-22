package com.assessment.engine.core;

import com.assessment.engine.annotation.AfterTask;
import com.assessment.engine.annotation.BeforeTask;
import com.assessment.engine.annotation.OnTaskError;
import com.assessment.engine.annotation.Task;
import com.assessment.engine.annotation.TaskComponent;
import com.assessment.engine.ioc.ContainerWrapper;
import com.assessment.engine.model.TaskDefinition;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovers {@link Task}-annotated methods on {@link TaskComponent} beans,
 * attaches {@link BeforeTask}, {@link AfterTask}, and {@link OnTaskError} hooks,
 * and validates the dependency DAG (missing dependencies and cycles).
 */
public class TaskRegistry {

    private final Map<String, TaskDefinition> tasks = new ConcurrentHashMap<>();

    /**
     * Scans all {@link TaskComponent} beans inside the provided {@link ContainerWrapper}.
     */
    public void discoverFromContainer(ContainerWrapper container) {
        Map<String, Object> components = container.getBeansWithAnnotation(TaskComponent.class);
        for (Object bean : components.values()) {
            registerComponentBean(bean);
        }
    }

    /**
     * Inspects a single bean instance and registers all {@link Task} methods found on it.
     */
    public void registerComponentBean(Object bean) {
        if (bean == null) {
            return;
        }
        Class<?> targetClass = unwrapProxyClass(bean.getClass());
        TaskComponent componentAnn = targetClass.getAnnotation(TaskComponent.class);
        String group = componentAnn != null ? componentAnn.group() : "default";

        List<Method> allBefore = new ArrayList<>();
        List<Method> allAfter = new ArrayList<>();
        List<Method> allError = new ArrayList<>();
        List<Method> taskMethods = new ArrayList<>();

        for (Method method : targetClass.getDeclaredMethods()) {
            if (method.isAnnotationPresent(BeforeTask.class)) {
                allBefore.add(method);
            }
            if (method.isAnnotationPresent(AfterTask.class)) {
                allAfter.add(method);
            }
            if (method.isAnnotationPresent(OnTaskError.class)) {
                allError.add(method);
            }
            if (method.isAnnotationPresent(Task.class)) {
                taskMethods.add(method);
            }
        }

        for (Method method : taskMethods) {
            Task ann = method.getAnnotation(Task.class);
            String taskName = ann.name().isBlank() ? method.getName() : ann.name().trim();

            if (tasks.containsKey(taskName)) {
                throw new TaskEngineException("Duplicate task name registered: '" + taskName + "'");
            }

            List<Method> beforeHooks = filterHooks(allBefore, BeforeTask.class, taskName);
            List<Method> afterHooks = filterHooks(allAfter, AfterTask.class, taskName);
            List<Method> errorHooks = filterHooks(allError, OnTaskError.class, taskName);

            TaskDefinition definition = new TaskDefinition(
                    taskName,
                    ann.description(),
                    group,
                    ann.priority(),
                    ann.async(),
                    ann.retries(),
                    ann.retryDelayMs(),
                    ann.timeoutMs(),
                    Arrays.asList(ann.dependsOn()),
                    ann.enabled(),
                    bean,
                    method,
                    beforeHooks,
                    afterHooks,
                    errorHooks
            );
            tasks.put(taskName, definition);
        }
    }

    public TaskDefinition getTask(String taskName) {
        return tasks.get(taskName);
    }

    public Collection<TaskDefinition> getAllTasks() {
        return Collections.unmodifiableCollection(tasks.values());
    }

    public List<TaskDefinition> getTasksByGroup(String group) {
        List<TaskDefinition> result = new ArrayList<>();
        for (TaskDefinition def : tasks.values()) {
            if (def.getGroup().equalsIgnoreCase(group)) {
                result.add(def);
            }
        }
        return result;
    }

    public int size() {
        return tasks.size();
    }

    /**
     * Validates that all declared dependencies exist and that no cycles exist.
     * Returns the full list of tasks ordered topologically with priority tie-breaking.
     */
    public List<TaskDefinition> resolveExecutionOrder() {
        return resolveExecutionOrder(tasks.values());
    }

    /**
     * Computes a dependency-respecting, priority-aware topological order for the given subset.
     * Throws {@link TaskEngineException} if a dependency is missing or a cycle is detected.
     */
    public List<TaskDefinition> resolveExecutionOrder(Collection<TaskDefinition> subset) {
        Map<String, TaskDefinition> scope = new LinkedHashMap<>();
        for (TaskDefinition def : subset) {
            scope.put(def.getName(), def);
        }

        // Verify all dependencies exist inside the registry (and pull in any missing from scope)
        Deque<TaskDefinition> queue = new ArrayDeque<>(scope.values());
        while (!queue.isEmpty()) {
            TaskDefinition current = queue.poll();
            for (String dep : current.getDependencies()) {
                TaskDefinition depDef = tasks.get(dep);
                if (depDef == null) {
                    throw new TaskEngineException("Task '" + current.getName()
                            + "' declares unknown dependency '" + dep + "'");
                }
                if (!scope.containsKey(dep)) {
                    scope.put(dep, depDef);
                    queue.add(depDef);
                }
            }
        }

        Map<String, Integer> inDegree = new HashMap<>();
        Map<String, List<String>> adjacency = new HashMap<>();
        for (String name : scope.keySet()) {
            inDegree.put(name, 0);
            adjacency.put(name, new ArrayList<>());
        }

        for (TaskDefinition def : scope.values()) {
            for (String dep : def.getDependencies()) {
                adjacency.get(dep).add(def.getName());
                inDegree.put(def.getName(), inDegree.get(def.getName()) + 1);
            }
        }

        Comparator<TaskDefinition> byPriorityThenName = Comparator
                .comparingInt((TaskDefinition t) -> t.getPriority().getRank())
                .thenComparing(TaskDefinition::getName);

        PriorityQueue<TaskDefinition> ready = new PriorityQueue<>(byPriorityThenName);
        for (Map.Entry<String, Integer> entry : inDegree.entrySet()) {
            if (entry.getValue() == 0) {
                ready.add(scope.get(entry.getKey()));
            }
        }

        List<TaskDefinition> ordered = new ArrayList<>(scope.size());
        while (!ready.isEmpty()) {
            TaskDefinition next = ready.poll();
            ordered.add(next);
            for (String dependent : adjacency.get(next.getName())) {
                int newDeg = inDegree.get(dependent) - 1;
                inDegree.put(dependent, newDeg);
                if (newDeg == 0) {
                    ready.add(scope.get(dependent));
                }
            }
        }

        if (ordered.size() != scope.size()) {
            Set<String> remaining = new HashSet<>(scope.keySet());
            for (TaskDefinition t : ordered) {
                remaining.remove(t.getName());
            }
            throw new TaskEngineException("Cyclic dependency detected among tasks: " + remaining);
        }

        return ordered;
    }

    private List<Method> filterHooks(List<Method> methods, Class<?> annotationType, String taskName) {
        List<Method> matched = new ArrayList<>();
        for (Method method : methods) {
            String target = "";
            if (annotationType == BeforeTask.class) {
                target = method.getAnnotation(BeforeTask.class).task();
            } else if (annotationType == AfterTask.class) {
                target = method.getAnnotation(AfterTask.class).task();
            } else if (annotationType == OnTaskError.class) {
                target = method.getAnnotation(OnTaskError.class).task();
            }
            if (target.isBlank() || target.equals(taskName)) {
                matched.add(method);
            }
        }
        return matched;
    }

    /**
     * Unwraps CGLIB subclass proxies generated by Spring so annotations declared
     * on the original user class remain visible during reflection.
     */
    private Class<?> unwrapProxyClass(Class<?> candidate) {
        if (candidate.getName().contains("$$") && candidate.getSuperclass() != null
                && candidate.getSuperclass() != Object.class) {
            return candidate.getSuperclass();
        }
        return candidate;
    }
}
