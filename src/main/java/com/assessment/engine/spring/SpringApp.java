package com.assessment.engine.spring;

import com.assessment.engine.core.TaskExecutionEngine;
import com.assessment.engine.ioc.ContainerWrapper;
import com.assessment.engine.model.TaskResult;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.util.Map;

/**
 * Spring IoC / DI entry point demonstrating {@link SpringContainerWrapper},
 * automatic {@link TaskEngineBeanPostProcessor} registration, and DAG task execution.
 */
public class SpringApp {

    public static void main(String[] args) {
        System.out.println("=== Spring IoC/DI Wrapper & Annotation-Driven Task Engine ===");

        try (AnnotationConfigApplicationContext ctx =
                     new AnnotationConfigApplicationContext(TaskEngineAutoConfiguration.class)) {

            ContainerWrapper wrapper = ctx.getBean(ContainerWrapper.class);
            System.out.println("\nContainer: " + wrapper.getContainerType());
            System.out.println("Total Spring Beans: " + wrapper.getBeanNames().size());

            TaskExecutionEngine engine = wrapper.getBean(TaskExecutionEngine.class);
            System.out.println("Auto-Discovered Tasks via BeanPostProcessor: " + engine.getRegistry().size());
            engine.getRegistry().resolveExecutionOrder().forEach(t -> System.out.println("  - " + t));

            System.out.println("\nExecuting Spring-Managed Tasks...");
            Map<String, TaskResult> results = engine.executeAll();
            TaskExecutionEngine.printSummary(results);

            SpringOrderTasks orderTasks = wrapper.getBean(SpringOrderTasks.class);
            System.out.println("Spring Audit Log: " + orderTasks.getAuditLog());
        }
    }
}
