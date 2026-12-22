package com.assessment.engine;

import com.assessment.engine.core.TaskExecutionEngine;
import com.assessment.engine.ioc.ContainerWrapper;
import com.assessment.engine.model.TaskResult;
import com.assessment.engine.model.TaskStatus;
import com.assessment.engine.spring.SpringOrderTasks;
import com.assessment.engine.spring.TaskEngineAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JUnit 5 integration test verifying Spring IoC/DI container wrapping,
 * {@code BeanPostProcessor} task discovery, and DAG workflow execution.
 */
class SpringContainerIntegrationTest {

    @Test
    void springContainerWrapsAndExecutesAnnotatedWorkflow() {
        try (AnnotationConfigApplicationContext ctx =
                     new AnnotationConfigApplicationContext(TaskEngineAutoConfiguration.class)) {

            ContainerWrapper wrapper = ctx.getBean(ContainerWrapper.class);
            assertNotNull(wrapper);
            assertTrue(wrapper.getContainerType().contains("Spring"));
            assertTrue(wrapper.containsBean("springOrderTasks"));

            TaskExecutionEngine engine = wrapper.getBean(TaskExecutionEngine.class);
            assertEquals(4, engine.getRegistry().size());

            Map<String, TaskResult> results = engine.executeAll();
            assertEquals(TaskStatus.SUCCESS, results.get("validateOrder").getStatus());
            assertEquals(TaskStatus.SUCCESS, results.get("reserveInventory").getStatus());
            assertEquals(TaskStatus.SUCCESS, results.get("chargePayment").getStatus());
            assertEquals(TaskStatus.SUCCESS, results.get("notifyCustomer").getStatus());

            SpringOrderTasks orderTasks = wrapper.getBean(SpringOrderTasks.class);
            assertFalse(orderTasks.getAuditLog().isEmpty());
            assertTrue(orderTasks.getAuditLog().contains("BEFORE:validateOrder"));
            assertTrue(orderTasks.getAuditLog().contains("AFTER:notifyCustomer"));
        }
    }
}
