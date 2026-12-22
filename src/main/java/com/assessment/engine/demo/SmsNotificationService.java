package com.assessment.engine.demo;

import com.assessment.engine.annotation.ManagedBean;
import com.assessment.engine.annotation.QualifierName;

@ManagedBean("smsNotifier")
@QualifierName("sms")
public class SmsNotificationService implements NotificationService {

    @Override
    public void send(String recipient, String message) {
        System.out.printf("    >> [SMS -> %s] %s%n", recipient, message);
    }

    @Override
    public String getChannel() {
        return "SMS";
    }
}
