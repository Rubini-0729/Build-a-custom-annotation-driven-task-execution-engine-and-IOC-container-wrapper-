package com.assessment.engine.demo;

import com.assessment.engine.annotation.Task;
import com.assessment.engine.annotation.TaskComponent;
import com.assessment.engine.model.TaskPriority;

/**
 * Additional task component demonstrating priority ordering, disabled tasks,
 * timeout enforcement, and cascading skip when a dependency times out.
 */
@TaskComponent(group = "reporting")
public class ReportingTasks {

    @Task(name = "generateReport",
          description = "Fast low-priority reporting task",
          priority = TaskPriority.LOW)
    public String generateReport() {
        return "report-2026-12-21.pdf";
    }

    @Task(name = "slowExport",
          description = "Demonstrates timeout enforcement",
          priority = TaskPriority.LOW,
          timeoutMs = 80)
    public void slowExport() throws InterruptedException {
        Thread.sleep(500);
    }

    @Task(name = "archiveExport",
          description = "Automatically skipped because slowExport times out",
          dependsOn = {"slowExport"})
    public void archiveExport() {
        System.out.println("    Should never run because slowExport timed out");
    }

    @Task(name = "legacyCleanup",
          description = "Disabled task skipped by engine",
          enabled = false)
    public void legacyCleanup() {
        System.out.println("    Should never run because task is disabled");
    }
}
