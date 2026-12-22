package com.assessment.engine.spring;

import com.assessment.engine.annotation.AfterTask;
import com.assessment.engine.annotation.BeforeTask;
import com.assessment.engine.annotation.Task;
import com.assessment.engine.annotation.TaskComponent;
import com.assessment.engine.demo.NotificationService;
import com.assessment.engine.model.TaskExecutionContext;
import com.assessment.engine.model.TaskPriority;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Spring-managed task component using standard Spring DI annotations
 * ({@link Component}, {@link Autowired}, {@link Qualifier}, {@link PostConstruct}, {@link PreDestroy})
 * combined with custom {@link TaskComponent} / {@link Task} execution annotations.
 */
@Component
@TaskComponent(group = "spring-workflow")
public class SpringOrderTasks {

    private final NotificationService emailNotifier;
    private NotificationService slackNotifier;
    private final List<String> auditLog = new CopyOnWriteArrayList<>();

    @Autowired
    public SpringOrderTasks(@Qualifier("springEmail") NotificationService emailNotifier) {
        this.emailNotifier = emailNotifier;
    }

    @Autowired
    public void setSlackNotifier(@Qualifier("springSlack") NotificationService slackNotifier) {
        this.slackNotifier = slackNotifier;
    }

    @PostConstruct
    public void onInit() {
        System.out.println("  [SPRING-LIFECYCLE] SpringOrderTasks initialized via @PostConstruct");
    }

    @PreDestroy
    public void onDestroy() {
        System.out.printf("  [SPRING-LIFECYCLE] SpringOrderTasks destroyed (%d events logged)%n", auditLog.size());
    }

    @BeforeTask
    public void logStart(TaskExecutionContext ctx) {
        auditLog.add("BEFORE:" + ctx.getTaskName());
    }

    @AfterTask
    public void logEnd(TaskExecutionContext ctx) {
        auditLog.add("AFTER:" + ctx.getTaskName());
    }

    @Task(name = "validateOrder",
          description = "Validates incoming customer order",
          priority = TaskPriority.CRITICAL)
    public String validateOrder(TaskExecutionContext ctx) {
        ctx.putAttribute("orderId", "ORD-2026-101");
        return "VALID";
    }

    @Task(name = "reserveInventory",
          description = "Reserves stock asynchronously",
          priority = TaskPriority.HIGH,
          async = true,
          dependsOn = {"validateOrder"})
    public boolean reserveInventory(TaskExecutionContext ctx) throws InterruptedException {
        Thread.sleep(40);
        ctx.putAttribute("inventoryReserved", true);
        return true;
    }

    @Task(name = "chargePayment",
          description = "Processes payment asynchronously",
          priority = TaskPriority.HIGH,
          async = true,
          retries = 1,
          retryDelayMs = 30,
          dependsOn = {"validateOrder"})
    public String chargePayment(TaskExecutionContext ctx) throws InterruptedException {
        Thread.sleep(40);
        ctx.putAttribute("paymentStatus", "PAID");
        return "TXN-9988";
    }

    @Task(name = "notifyCustomer",
          description = "Dispatches notifications via Spring-injected beans",
          priority = TaskPriority.NORMAL,
          dependsOn = {"reserveInventory", "chargePayment"})
    public String notifyCustomer(TaskExecutionContext ctx) {
        String orderId = ctx.getAttribute("orderId", String.class);
        String msg = "Order " + orderId + " confirmed and paid";
        emailNotifier.send("customer@example.com", msg);
        slackNotifier.send("#order-alerts", msg);
        return msg;
    }

    public List<String> getAuditLog() {
        return List.copyOf(auditLog);
    }
}
