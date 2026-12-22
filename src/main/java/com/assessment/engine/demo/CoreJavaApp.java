package com.assessment.engine.demo;

import com.assessment.engine.core.LoggingExecutionListener;
import com.assessment.engine.core.TaskExecutionEngine;
import com.assessment.engine.core.TaskRegistry;
import com.assessment.engine.ioc.CustomIoCContainer;
import com.assessment.engine.model.TaskResult;

import java.util.Map;

/**
 * Zero-dependency Core Java entry point running the full annotation-driven
 * task execution engine on top of {@link CustomIoCContainer}.
 */
public class CoreJavaApp {

    public static void main(String[] args) {
        System.out.println("=== Core Java Mini-IoC & Annotation-Driven Task Engine ===");

        try (CustomIoCContainer container = new CustomIoCContainer("com.assessment.engine.demo")) {
            container.initializeSingletons();

            System.out.println("\nContainer: " + container.getContainerType());
            System.out.println("Registered Beans:");
            for (String line : container.getBeanDefinitionsSummary()) {
                System.out.println("  - " + line);
            }

            TaskRegistry registry = new TaskRegistry();
            registry.discoverFromContainer(container);

            System.out.println("\nDiscovered Tasks (" + registry.size() + "):");
            registry.resolveExecutionOrder().forEach(def -> System.out.println("  - " + def));

            System.out.println("\nExecuting Tasks...");
            try (TaskExecutionEngine engine = new TaskExecutionEngine(registry)) {
                engine.addListener(new LoggingExecutionListener());
                Map<String, TaskResult> results = engine.executeAll();
                TaskExecutionEngine.printSummary(results);
            }

            AuditService audit = container.getBean(AuditService.class);
            System.out.println("Audit Trail Entries: " + audit.getEntries().size());
            audit.getEntries().forEach(e -> System.out.println("  * " + e));
        }
    }
}
