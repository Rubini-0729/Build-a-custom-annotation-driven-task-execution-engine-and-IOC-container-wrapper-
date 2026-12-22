package com.assessment.engine.demo;

import com.assessment.engine.annotation.DestroyMethod;
import com.assessment.engine.annotation.InitMethod;
import com.assessment.engine.annotation.ManagedBean;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Singleton audit log service demonstrating {@link InitMethod} and {@link DestroyMethod}.
 */
@ManagedBean("auditService")
public class AuditService {

    private final List<String> entries = new CopyOnWriteArrayList<>();

    @InitMethod
    public void init() {
        System.out.println("  [LIFECYCLE] AuditService initialized");
    }

    public void record(String event) {
        entries.add(event);
    }

    public List<String> getEntries() {
        return Collections.unmodifiableList(entries);
    }

    @DestroyMethod
    public void shutdown() {
        System.out.printf("  [LIFECYCLE] AuditService closing (%d audit entries recorded)%n", entries.size());
    }
}
