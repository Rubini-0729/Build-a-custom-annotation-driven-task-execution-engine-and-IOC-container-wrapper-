package com.assessment.engine.demo;

import com.assessment.engine.annotation.ManagedBean;
import com.assessment.engine.annotation.QualifierName;

@ManagedBean("emailNotifier")
@QualifierName("email")
public class EmailNotificationService implements NotificationService {

    @Override
    public void send(String recipient, String message) {
        System.out.printf("    >> [EMAIL -> %s] %s%n", recipient, message);
    }

    @Override
    public String getChannel() {
        return "EMAIL";
    }
}
