package com.assessment.engine;

import com.assessment.engine.annotation.BeanScope;
import com.assessment.engine.annotation.DestroyMethod;
import com.assessment.engine.annotation.InitMethod;
import com.assessment.engine.annotation.Inject;
import com.assessment.engine.annotation.ManagedBean;
import com.assessment.engine.annotation.Task;
import com.assessment.engine.annotation.TaskComponent;
import com.assessment.engine.core.TaskEngineException;
import com.assessment.engine.core.TaskExecutionEngine;
import com.assessment.engine.core.TaskRegistry;
import com.assessment.engine.demo.AuditService;
import com.assessment.engine.demo.DataPipelineTasks;
import com.assessment.engine.demo.NotificationService;
import com.assessment.engine.ioc.CustomIoCContainer;
import com.assessment.engine.ioc.IoCException;
import com.assessment.engine.model.TaskPriority;
import com.assessment.engine.model.TaskResult;
import com.assessment.engine.model.TaskStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Self-contained Core Java verification suite runnable directly with {@code javac} and {@code java}
 * (zero external test framework required).
 */
public class CoreEngineTestRunner {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        System.out.println("=== Running Core Engine & IoC Test Suite ===");

        runTest("IoC singleton scope & DI injection", CoreEngineTestRunner::testSingletonAndInjection);
        runTest("IoC prototype scope returns distinct instances", CoreEngineTestRunner::testPrototypeScope);
        runTest("IoC circular dependency detection", CoreEngineTestRunner::testCircularDependencyDetection);
        runTest("IoC ambiguous bean throws without qualifier", CoreEngineTestRunner::testAmbiguousBeanThrows);
        runTest("IoC @InitMethod and @DestroyMethod lifecycle", CoreEngineTestRunner::testLifecycleCallbacks);
        runTest("DAG cycle detection in TaskRegistry", CoreEngineTestRunner::testDagCycleDetection);
        runTest("DAG missing dependency detection", CoreEngineTestRunner::testMissingDependencyDetection);
        runTest("Full pipeline execution (retry, async, timeout, skip, hooks)", CoreEngineTestRunner::testFullPipelineExecution);
        runTest("Single task execution pulls transitive dependencies", CoreEngineTestRunner::testExecuteSingleTaskWithDeps);
        runTest("Priority ordering for independent tasks", CoreEngineTestRunner::testPriorityOrdering);

        System.out.printf("%nTest Results: %d passed, %d failed%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void runTest(String name, Runnable test) {
        try {
            test.run();
            passed++;
            System.out.println("  [PASS] " + name);
        } catch (Throwable t) {
            failed++;
            System.out.println("  [FAIL] " + name + " -> " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    private static void testSingletonAndInjection() {
        try (CustomIoCContainer container = new CustomIoCContainer("com.assessment.engine.demo")) {
            AuditService a1 = container.getBean(AuditService.class);
            AuditService a2 = container.getBean("auditService", AuditService.class);
            assertTrue(a1 == a2, "Singleton beans should return identical instance");

            DataPipelineTasks pipeline = container.getBean(DataPipelineTasks.class);
            assertTrue(pipeline != null, "Pipeline bean must be created with constructor, field, and setter DI");
        }
    }

    private static void testPrototypeScope() {
        try (CustomIoCContainer container = new CustomIoCContainer()) {
            container.registerBean(PrototypeBean.class);
            PrototypeBean p1 = container.getBean(PrototypeBean.class);
            PrototypeBean p2 = container.getBean(PrototypeBean.class);
            assertTrue(p1 != p2, "Prototype beans must be distinct instances");
        }
    }

    private static void testCircularDependencyDetection() {
        try (CustomIoCContainer container = new CustomIoCContainer()) {
            container.registerBean(CycleA.class);
            container.registerBean(CycleB.class);
            assertThrows(IoCException.class, () -> container.getBean(CycleA.class), "Circular dependency must throw IoCException");
        }
    }

    private static void testAmbiguousBeanThrows() {
        try (CustomIoCContainer container = new CustomIoCContainer("com.assessment.engine.demo")) {
            assertThrows(IoCException.class, () -> container.getBean(NotificationService.class),
                    "Two NotificationService beans without qualifier must throw IoCException");
        }
    }

    private static void testLifecycleCallbacks() {
        LifecycleBean.INIT_CALLED.set(false);
        LifecycleBean.DESTROY_CALLED.set(false);
        try (CustomIoCContainer container = new CustomIoCContainer()) {
            container.registerBean(LifecycleBean.class);
            container.getBean(LifecycleBean.class);
            assertTrue(LifecycleBean.INIT_CALLED.get(), "@InitMethod must execute after creation");
        }
        assertTrue(LifecycleBean.DESTROY_CALLED.get(), "@DestroyMethod must execute on container.close()");
    }

    private static void testDagCycleDetection() {
        TaskRegistry registry = new TaskRegistry();
        registry.registerComponentBean(new CyclicTasks());
        assertThrows(TaskEngineException.class, registry::resolveExecutionOrder, "Cyclic task graph must throw TaskEngineException");
    }

    private static void testMissingDependencyDetection() {
        TaskRegistry registry = new TaskRegistry();
        registry.registerComponentBean(new MissingDepTasks());
        assertThrows(TaskEngineException.class, registry::resolveExecutionOrder, "Missing dependency must throw TaskEngineException");
    }

    private static void testFullPipelineExecution() {
        try (CustomIoCContainer container = new CustomIoCContainer("com.assessment.engine.demo")) {
            TaskRegistry registry = new TaskRegistry();
            registry.discoverFromContainer(container);
            try (TaskExecutionEngine engine = new TaskExecutionEngine(registry)) {
                Map<String, TaskResult> results = engine.executeAll();

                assertEquals(TaskStatus.SUCCESS, results.get("fetchData").getStatus(), "fetchData should succeed after retry");
                assertEquals(2, results.get("fetchData").getAttempts(), "fetchData should take 2 attempts");
                assertEquals(TaskStatus.SUCCESS, results.get("validateData").getStatus(), "validateData should succeed");
                assertEquals(TaskStatus.SUCCESS, results.get("enrichData").getStatus(), "enrichData should succeed");
                assertEquals(TaskStatus.SUCCESS, results.get("publishSummary").getStatus(), "publishSummary should succeed");
                assertEquals(TaskStatus.SUCCESS, results.get("generateReport").getStatus(), "generateReport should succeed");
                assertEquals(TaskStatus.TIMED_OUT, results.get("slowExport").getStatus(), "slowExport should time out");
                assertEquals(TaskStatus.SKIPPED, results.get("archiveExport").getStatus(), "archiveExport should be skipped");
                assertEquals(TaskStatus.SKIPPED, results.get("legacyCleanup").getStatus(), "legacyCleanup should be skipped");

                AuditService audit = container.getBean(AuditService.class);
                assertTrue(audit.getEntries().size() >= 8, "Hooks should record START/END entries in AuditService");
            }
        }
    }

    private static void testExecuteSingleTaskWithDeps() {
        try (CustomIoCContainer container = new CustomIoCContainer("com.assessment.engine.demo")) {
            TaskRegistry registry = new TaskRegistry();
            registry.discoverFromContainer(container);
            try (TaskExecutionEngine engine = new TaskExecutionEngine(registry)) {
                Map<String, TaskResult> results = engine.executeTask("publishSummary");
                assertEquals(4, results.size(), "publishSummary should pull in fetchData, validateData, enrichData");
                assertEquals(TaskStatus.SUCCESS, results.get("publishSummary").getStatus(), "publishSummary should succeed");
            }
        }
    }

    private static void testPriorityOrdering() {
        PriorityOrderTasks component = new PriorityOrderTasks();
        TaskRegistry registry = new TaskRegistry();
        registry.registerComponentBean(component);
        try (TaskExecutionEngine engine = new TaskExecutionEngine(registry)) {
            engine.executeAll();
        }
        assertEquals(List.of("criticalTask", "highTask", "normalTask", "lowTask"), component.order,
                "Independent sync tasks must run in strict priority order");
    }

    private static void assertTrue(boolean condition, String msg) {
        if (!condition) {
            throw new AssertionError(msg);
        }
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError(msg + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    private static void assertThrows(Class<? extends Throwable> expectedType, Runnable action, String msg) {
        try {
            action.run();
        } catch (Throwable t) {
            if (expectedType.isInstance(t)) {
                return;
            }
            throw new AssertionError(msg + " (expected " + expectedType.getSimpleName() + ", got " + t.getClass().getSimpleName() + ")");
        }
        throw new AssertionError(msg + " (no exception thrown)");
    }

    // ---- Test Fixtures ----

    @ManagedBean(scope = BeanScope.PROTOTYPE)
    static class PrototypeBean {}

    @ManagedBean
    static class CycleA {
        @Inject CycleB b;
    }

    @ManagedBean
    static class CycleB {
        @Inject CycleA a;
    }

    @ManagedBean
    static class LifecycleBean {
        static final AtomicBoolean INIT_CALLED = new AtomicBoolean(false);
        static final AtomicBoolean DESTROY_CALLED = new AtomicBoolean(false);

        @InitMethod void onInit() { INIT_CALLED.set(true); }
        @DestroyMethod void onDestroy() { DESTROY_CALLED.set(true); }
    }

    @TaskComponent
    static class CyclicTasks {
        @Task(name = "taskX", dependsOn = {"taskY"}) void x() {}
        @Task(name = "taskY", dependsOn = {"taskX"}) void y() {}
    }

    @TaskComponent
    static class MissingDepTasks {
        @Task(name = "orphan", dependsOn = {"doesNotExist"}) void orphan() {}
    }

    @TaskComponent
    static class PriorityOrderTasks {
        final List<String> order = new ArrayList<>();

        @Task(name = "lowTask", priority = TaskPriority.LOW) void low() { order.add("lowTask"); }
        @Task(name = "normalTask", priority = TaskPriority.NORMAL) void normal() { order.add("normalTask"); }
        @Task(name = "highTask", priority = TaskPriority.HIGH) void high() { order.add("highTask"); }
        @Task(name = "criticalTask", priority = TaskPriority.CRITICAL) void critical() { order.add("criticalTask"); }
    }
}
