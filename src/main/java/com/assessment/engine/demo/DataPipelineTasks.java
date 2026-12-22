package com.assessment.engine.demo;

import com.assessment.engine.annotation.AfterTask;
import com.assessment.engine.annotation.BeforeTask;
import com.assessment.engine.annotation.Inject;
import com.assessment.engine.annotation.OnTaskError;
import com.assessment.engine.annotation.QualifierName;
import com.assessment.engine.annotation.Task;
import com.assessment.engine.annotation.TaskComponent;
import com.assessment.engine.model.TaskExecutionContext;
import com.assessment.engine.model.TaskPriority;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Sample ETL pipeline demonstrating dependencies, retries, async fan-out,
 * shared context propagation, DI (constructor + field + setter), and lifecycle hooks.
 */
@TaskComponent(group = "pipeline")
public class DataPipelineTasks {

    private final AuditService auditService;

    @Inject
    @QualifierName("email")
    private NotificationService emailNotifier;

    private NotificationService smsNotifier;
    private final AtomicInteger fetchAttempts = new AtomicInteger(0);

    @Inject
    public DataPipelineTasks(AuditService auditService) {
        this.auditService = auditService;
    }

    @Inject
    public void setSmsNotifier(@QualifierName("sms") NotificationService smsNotifier) {
        this.smsNotifier = smsNotifier;
    }

    @BeforeTask
    public void beforeAnyTask(TaskExecutionContext ctx) {
        auditService.record("START:" + ctx.getTaskName() + "#" + ctx.getAttempt());
    }

    @AfterTask
    public void afterAnyTask(TaskExecutionContext ctx) {
        auditService.record("END:" + ctx.getTaskName() + "#" + ctx.getAttempt());
    }

    @OnTaskError
    public void handleError(TaskExecutionContext ctx, Throwable error) {
        auditService.record("ERROR:" + ctx.getTaskName() + "->" + error.getMessage());
    }

    @Task(name = "fetchData",
          description = "Simulates a flaky remote API fetch that succeeds on retry #2",
          priority = TaskPriority.CRITICAL,
          retries = 2,
          retryDelayMs = 50)
    public int fetchData(TaskExecutionContext ctx) {
        int attempt = fetchAttempts.incrementAndGet();
        if (attempt < 2) {
            throw new IllegalStateException("Transient network hiccup on attempt " + attempt);
        }
        int records = 250;
        ctx.putAttribute("recordCount", records);
        return records;
    }

    @Task(name = "validateData",
          description = "Validates fetched dataset asynchronously",
          priority = TaskPriority.HIGH,
          async = true,
          dependsOn = {"fetchData"})
    public boolean validateData(TaskExecutionContext ctx) throws InterruptedException {
        Thread.sleep(60);
        Integer count = ctx.getAttribute("recordCount", Integer.class);
        boolean valid = count != null && count > 0;
        ctx.putAttribute("dataValid", valid);
        return valid;
    }

    @Task(name = "enrichData",
          description = "Enriches dataset asynchronously in parallel with validation",
          priority = TaskPriority.HIGH,
          async = true,
          dependsOn = {"fetchData"})
    public String enrichData(TaskExecutionContext ctx) throws InterruptedException {
        Thread.sleep(60);
        ctx.putAttribute("region", "AP-SOUTH-1");
        return "enriched:AP-SOUTH-1";
    }

    @Task(name = "publishSummary",
          description = "Publishes completion alert using injected email & SMS notifiers",
          priority = TaskPriority.NORMAL,
          dependsOn = {"validateData", "enrichData"})
    public String publishSummary(TaskExecutionContext ctx) {
        Integer count = ctx.getAttribute("recordCount", Integer.class);
        String region = ctx.getAttribute("region", String.class);
        String msg = "Processed " + count + " records in " + region;
        emailNotifier.send("ops@example.com", msg);
        smsNotifier.send("+91-90000-00000", msg);
        return msg;
    }
}
