package com.assessment.engine.spring;

import com.assessment.engine.core.LoggingExecutionListener;
import com.assessment.engine.core.TaskExecutionEngine;
import com.assessment.engine.core.TaskRegistry;
import com.assessment.engine.demo.NotificationService;
import com.assessment.engine.ioc.ContainerWrapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Spring Java-based configuration wiring the {@link TaskRegistry},
 * {@link TaskEngineBeanPostProcessor}, managed {@link ExecutorService},
 * {@link TaskExecutionEngine}, and {@link ContainerWrapper}.
 */
@Configuration
@ComponentScan(basePackages = "com.assessment.engine.spring")
public class TaskEngineAutoConfiguration {

    @Bean
    public TaskRegistry taskRegistry() {
        return new TaskRegistry();
    }

    @Bean
    public static TaskEngineBeanPostProcessor taskEngineBeanPostProcessor(TaskRegistry taskRegistry) {
        return new TaskEngineBeanPostProcessor(taskRegistry);
    }

    @Bean(destroyMethod = "shutdown")
    public ExecutorService taskExecutorService() {
        return Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "spring-task-worker");
            t.setDaemon(true);
            return t;
        });
    }

    @Bean(destroyMethod = "close")
    public TaskExecutionEngine taskExecutionEngine(TaskRegistry taskRegistry, ExecutorService taskExecutorService) {
        TaskExecutionEngine engine = new TaskExecutionEngine(taskRegistry, taskExecutorService);
        engine.addListener(new LoggingExecutionListener());
        return engine;
    }

    @Bean
    public ContainerWrapper containerWrapper(ApplicationContext context) {
        if (context instanceof AnnotationConfigApplicationContext acac) {
            return new SpringContainerWrapper(acac);
        }
        throw new IllegalStateException("Expected AnnotationConfigApplicationContext but got " + context.getClass().getName());
    }

    @Bean
    @Qualifier("springEmail")
    public NotificationService springEmailNotifier() {
        return new NotificationService() {
            @Override
            public void send(String recipient, String message) {
                System.out.printf("    >> [SPRING-EMAIL -> %s] %s%n", recipient, message);
            }

            @Override
            public String getChannel() {
                return "SPRING_EMAIL";
            }
        };
    }

    @Bean
    @Qualifier("springSlack")
    public NotificationService springSlackNotifier() {
        return new NotificationService() {
            @Override
            public void send(String recipient, String message) {
                System.out.printf("    >> [SPRING-SLACK -> %s] %s%n", recipient, message);
            }

            @Override
            public String getChannel() {
                return "SPRING_SLACK";
            }
        };
    }
}
