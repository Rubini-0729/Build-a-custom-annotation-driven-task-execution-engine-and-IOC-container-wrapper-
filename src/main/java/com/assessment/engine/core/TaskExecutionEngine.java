package com.assessment.engine.core;

import com.assessment.engine.model.TaskDefinition;
import com.assessment.engine.model.TaskExecutionContext;
import com.assessment.engine.model.TaskResult;
import com.assessment.engine.model.TaskStatus;

import java.io.Closeable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Core annotation-driven task execution engine.
 *
 * <p>Capabilities:</p>
 * <ul>
 *     <li>Dependency-aware DAG scheduling with priority tie-breaking</li>
 *     <li>Concurrent execution of {@code async = true} tasks on a managed thread pool</li>
 *     <li>Automatic retries with exponential backoff</li>
 *     <li>Per-task timeout enforcement without starving the worker pool</li>
 *     <li>Lifecycle hooks ({@code @BeforeTask}, {@code @AfterTask}, {@code @OnTaskError})</li>
 *     <li>Observer listeners for execution telemetry</li>
 *     <li>Shared {@link TaskExecutionContext} propagation across tasks</li>
 * </ul>
 */
public class TaskExecutionEngine implements Closeable {

    private static final long MAX_RETRY_DELAY_MS = 5_000L;

    private final TaskRegistry registry;
    private final ExecutorService asyncExecutor;
    private final ExecutorService timeoutExecutor;
    private final boolean ownsAsyncExecutor;
    private final List<TaskExecutionListener> listeners = new CopyOnWriteArrayList<>();

    public TaskExecutionEngine(TaskRegistry registry) {
        this(registry, createNamedPool("task-worker", Math.max(4, Runtime.getRuntime().availableProcessors())), true);
    }

    public TaskExecutionEngine(TaskRegistry registry, ExecutorService executorService) {
        this(registry, executorService, false);
    }

    private TaskExecutionEngine(TaskRegistry registry, ExecutorService asyncExecutor, boolean ownsAsyncExecutor) {
        this.registry = registry;
        this.asyncExecutor = asyncExecutor;
        this.ownsAsyncExecutor = ownsAsyncExecutor;
        this.timeoutExecutor = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "task-timeout-guard");
            t.setDaemon(true);
            return t;
        });
    }

    public TaskExecutionEngine addListener(TaskExecutionListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
        return this;
    }

    public TaskRegistry getRegistry() {
        return registry;
    }

    /**
     * Executes every registered task in dependency- and priority-safe order.
     */
    public Map<String, TaskResult> executeAll() {
        return executeSubset(registry.getAllTasks());
    }

    /**
     * Executes all tasks belonging to the given logical group (plus any prerequisites).
     */
    public Map<String, TaskResult> executeGroup(String group) {
        List<TaskDefinition> groupTasks = registry.getTasksByGroup(group);
        if (groupTasks.isEmpty()) {
            return Collections.emptyMap();
        }
        return executeSubset(groupTasks);
    }

    /**
     * Executes a single named task (plus any prerequisites declared via {@code dependsOn}).
     */
    public Map<String, TaskResult> executeTask(String taskName) {
        TaskDefinition def = registry.getTask(taskName);
        if (def == null) {
            throw new TaskEngineException("No task found with name '" + taskName + "'");
        }
        return executeSubset(Collections.singletonList(def));
    }

    private Map<String, TaskResult> executeSubset(Collection<TaskDefinition> subset) {
        // Validate DAG and pull in transitive dependencies
        List<TaskDefinition> ordered = registry.resolveExecutionOrder(subset);
        Map<String, TaskDefinition> scope = new LinkedHashMap<>();
        for (TaskDefinition def : ordered) {
            scope.put(def.getName(), def);
        }

        Map<String, Object> sharedAttributes = new ConcurrentHashMap<>();
        Map<String, TaskResult> results = new ConcurrentHashMap<>();
        Set<String> pending = new HashSet<>(scope.keySet());

        Map<String, Integer> inDegree = new HashMap<>();
        Map<String, List<String>> dependents = new HashMap<>();
        for (TaskDefinition def : scope.values()) {
            inDegree.put(def.getName(), def.getDependencies().size());
            dependents.putIfAbsent(def.getName(), new ArrayList<>());
            for (String dep : def.getDependencies()) {
                dependents.computeIfAbsent(dep, k -> new ArrayList<>()).add(def.getName());
            }
        }

        Comparator<TaskDefinition> byPriorityThenName = Comparator
                .comparingInt((TaskDefinition t) -> t.getPriority().getRank())
                .thenComparing(TaskDefinition::getName);

        while (!pending.isEmpty()) {
            List<TaskDefinition> readyWave = new ArrayList<>();
            for (String name : pending) {
                if (inDegree.get(name) == 0) {
                    readyWave.add(scope.get(name));
                }
            }
            if (readyWave.isEmpty()) {
                throw new TaskEngineException("Execution stalled with unresolved tasks: " + pending);
            }
            readyWave.sort(byPriorityThenName);

            List<TaskDefinition> asyncTasks = new ArrayList<>();
            List<TaskDefinition> syncTasks = new ArrayList<>();
            for (TaskDefinition def : readyWave) {
                if (def.isAsync() && def.isEnabled() && allDependenciesSucceeded(def, results)) {
                    asyncTasks.add(def);
                } else {
                    syncTasks.add(def);
                }
            }

            // Launch async tasks in parallel
            List<CompletableFuture<Void>> futures = new ArrayList<>();
            for (TaskDefinition def : asyncTasks) {
                futures.add(CompletableFuture.runAsync(() -> {
                    TaskResult result = runSingleTask(def, sharedAttributes, results);
                    results.put(def.getName(), result);
                }, asyncExecutor));
            }

            // Run sync / skipped tasks in strict priority order on current thread
            for (TaskDefinition def : syncTasks) {
                TaskResult result = runSingleTask(def, sharedAttributes, results);
                results.put(def.getName(), result);
            }

            // Wait for this wave's async tasks to complete before unlocking dependents
            if (!futures.isEmpty()) {
                CompletableFuture.allOf(futures.toArray(new CompletableFuture<?>[0])).join();
            }

            for (TaskDefinition def : readyWave) {
                pending.remove(def.getName());
                for (String child : dependents.getOrDefault(def.getName(), Collections.emptyList())) {
                    inDegree.put(child, inDegree.get(child) - 1);
                }
            }
        }

        // Return results in topological + priority order for readable reporting
        Map<String, TaskResult> orderedResults = new LinkedHashMap<>();
        for (TaskDefinition def : ordered) {
            orderedResults.put(def.getName(), results.get(def.getName()));
        }
        return orderedResults;
    }

    private boolean allDependenciesSucceeded(TaskDefinition def, Map<String, TaskResult> results) {
        for (String dep : def.getDependencies()) {
            TaskResult depResult = results.get(dep);
            if (depResult == null || !depResult.isSuccess()) {
                return false;
            }
        }
        return true;
    }

    private TaskResult runSingleTask(TaskDefinition def,
                                     Map<String, Object> sharedAttributes,
                                     Map<String, TaskResult> completedResults) {
        if (!def.isEnabled()) {
            String reason = "Task is disabled (@Task(enabled = false))";
            notifySkipped(def, reason);
            return new TaskResult(def.getName(), def.getGroup(), TaskStatus.SKIPPED,
                    null, null, 0L, 0, Thread.currentThread().getName(), Instant.now());
        }

        for (String dep : def.getDependencies()) {
            TaskResult depResult = completedResults.get(dep);
            if (depResult == null || !depResult.isSuccess()) {
                String reason = "Dependency '" + dep + "' did not succeed (status="
                        + (depResult != null ? depResult.getStatus() : "MISSING") + ")";
                notifySkipped(def, reason);
                return new TaskResult(def.getName(), def.getGroup(), TaskStatus.SKIPPED,
                        null, null, 0L, 0, Thread.currentThread().getName(), Instant.now());
            }
        }

        String executionId = UUID.randomUUID().toString().substring(0, 8);
        long overallStart = System.nanoTime();
        int maxAttempts = 1 + def.getRetries();
        Throwable lastError = null;
        TaskStatus finalStatus = TaskStatus.FAILED;
        Object returnValue = null;
        int attemptsDone = 0;

        TaskExecutionContext lastContext = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            attemptsDone = attempt;
            TaskExecutionContext ctx = new TaskExecutionContext(
                    def.getName(), executionId, attempt, Instant.now(), sharedAttributes, completedResults);
            lastContext = ctx;

            notifyStarted(def, attempt);
            try {
                invokeLifecycleHooks(def.getBeanInstance(), def.getBeforeHooks(), ctx, null);
                returnValue = invokeTaskMethodWithOptionalTimeout(def, ctx);
                finalStatus = TaskStatus.SUCCESS;
                lastError = null;
                break;
            } catch (TimeoutException te) {
                lastError = te;
                finalStatus = TaskStatus.TIMED_OUT;
            } catch (Throwable ex) {
                lastError = unwrapInvocationException(ex);
                finalStatus = TaskStatus.FAILED;
            } finally {
                invokeLifecycleHooks(def.getBeanInstance(), def.getAfterHooks(), ctx, lastError);
            }

            if (attempt < maxAttempts) {
                long backoff = Math.min(MAX_RETRY_DELAY_MS, def.getRetryDelayMs() * (1L << (attempt - 1)));
                notifyRetrying(def, attempt, lastError, backoff);
                if (backoff > 0) {
                    try {
                        Thread.sleep(backoff);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        lastError = ie;
                        break;
                    }
                }
            }
        }

        if (finalStatus != TaskStatus.SUCCESS && lastError != null) {
            invokeLifecycleHooks(def.getBeanInstance(), def.getErrorHooks(), lastContext, lastError);
        }

        long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - overallStart);
        TaskResult result = new TaskResult(
                def.getName(),
                def.getGroup(),
                finalStatus,
                returnValue,
                lastError,
                durationMs,
                attemptsDone,
                Thread.currentThread().getName(),
                Instant.now()
        );
        notifyCompleted(def, result);
        return result;
    }

    private Object invokeTaskMethodWithOptionalTimeout(TaskDefinition def, TaskExecutionContext ctx)
            throws Throwable {
        Method method = def.getMethod();
        method.setAccessible(true);

        if (def.getTimeoutMs() <= 0) {
            return invokeMethodWithOptionalContext(def.getBeanInstance(), method, ctx, null);
        }

        Future<Object> future = timeoutExecutor.submit(() -> {
            try {
                return invokeMethodWithOptionalContext(def.getBeanInstance(), method, ctx, null);
            } catch (Throwable t) {
                if (t instanceof Exception e) {
                    throw e;
                }
                throw new RuntimeException(t);
            }
        });

        try {
            return future.get(def.getTimeoutMs(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException te) {
            future.cancel(true);
            throw new TimeoutException("Task '" + def.getName() + "' exceeded timeout of " + def.getTimeoutMs() + "ms");
        } catch (ExecutionException ee) {
            throw unwrapInvocationException(ee.getCause());
        } catch (InterruptedException ie) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw ie;
        }
    }

    private void invokeLifecycleHooks(Object target,
                                      List<Method> hooks,
                                      TaskExecutionContext ctx,
                                      Throwable error) {
        for (Method hook : hooks) {
            try {
                hook.setAccessible(true);
                invokeMethodWithOptionalContext(target, hook, ctx, error);
            } catch (Throwable hookError) {
                System.err.printf("  [HOOK-ERR] hook='%s.%s' failed: %s%n",
                        target.getClass().getSimpleName(), hook.getName(), hookError.getMessage());
            }
        }
    }

    private Object invokeMethodWithOptionalContext(Object target,
                                                   Method method,
                                                   TaskExecutionContext ctx,
                                                   Throwable error)
            throws InvocationTargetException, IllegalAccessException {
        Class<?>[] paramTypes = method.getParameterTypes();
        if (paramTypes.length == 0) {
            return method.invoke(target);
        }
        Object[] args = new Object[paramTypes.length];
        for (int i = 0; i < paramTypes.length; i++) {
            if (TaskExecutionContext.class.isAssignableFrom(paramTypes[i])) {
                args[i] = ctx;
            } else if (Throwable.class.isAssignableFrom(paramTypes[i])) {
                args[i] = error;
            } else {
                throw new TaskEngineException("Unsupported parameter type " + paramTypes[i].getName()
                        + " in method '" + method.getName() + "'");
            }
        }
        return method.invoke(target, args);
    }

    private Throwable unwrapInvocationException(Throwable t) {
        Throwable current = t;
        while ((current instanceof InvocationTargetException || current instanceof ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private void notifyStarted(TaskDefinition def, int attempt) {
        for (TaskExecutionListener l : listeners) {
            l.onTaskStarted(def, attempt);
        }
    }

    private void notifyRetrying(TaskDefinition def, int attempt, Throwable error, long delayMs) {
        for (TaskExecutionListener l : listeners) {
            l.onTaskRetrying(def, attempt, error, delayMs);
        }
    }

    private void notifyCompleted(TaskDefinition def, TaskResult result) {
        for (TaskExecutionListener l : listeners) {
            l.onTaskCompleted(def, result);
        }
    }

    private void notifySkipped(TaskDefinition def, String reason) {
        for (TaskExecutionListener l : listeners) {
            l.onTaskSkipped(def, reason);
        }
    }

    /**
     * Prints a formatted execution summary table to standard output.
     */
    public static void printSummary(Map<String, TaskResult> results) {
        System.out.println("\n================ TASK EXECUTION SUMMARY ================");
        System.out.printf("%-24s %-12s %-10s %-8s %-10s%n", "TASK", "GROUP", "STATUS", "TRIES", "DURATION");
        System.out.println("--------------------------------------------------------");
        int success = 0, failed = 0, skipped = 0, timedOut = 0;
        for (TaskResult r : results.values()) {
            System.out.printf("%-24s %-12s %-10s %-8d %dms%n",
                    r.getTaskName(), r.getGroup(), r.getStatus(), r.getAttempts(), r.getDurationMs());
            switch (r.getStatus()) {
                case SUCCESS -> success++;
                case FAILED -> failed++;
                case SKIPPED -> skipped++;
                case TIMED_OUT -> timedOut++;
                default -> {}
            }
        }
        System.out.println("--------------------------------------------------------");
        System.out.printf("Total: %d | Success: %d | Failed: %d | TimedOut: %d | Skipped: %d%n",
                results.size(), success, failed, timedOut, skipped);
        System.out.println("========================================================\n");
    }

    private static ExecutorService createNamedPool(String prefix, int size) {
        AtomicInteger counter = new AtomicInteger(1);
        return Executors.newFixedThreadPool(size, r -> {
            Thread t = new Thread(r, prefix + "-" + counter.getAndIncrement());
            t.setDaemon(true);
            return t;
        });
    }

    @Override
    public void close() {
        if (ownsAsyncExecutor) {
            asyncExecutor.shutdown();
            try {
                if (!asyncExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                    asyncExecutor.shutdownNow();
                }
            } catch (InterruptedException e) {
                asyncExecutor.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
        timeoutExecutor.shutdownNow();
    }
}
