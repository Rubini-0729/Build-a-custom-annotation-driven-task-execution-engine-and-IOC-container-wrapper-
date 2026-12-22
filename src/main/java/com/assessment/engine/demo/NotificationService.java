package com.assessment.engine.demo;

/**
 * Abstraction injected into task components to demonstrate polymorphic DI
 * and {@code @QualifierName} disambiguation.
 */
public interface NotificationService {
    void send(String recipient, String message);
    String getChannel();
}
