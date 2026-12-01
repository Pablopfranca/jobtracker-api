package com.jobtracker.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.email.provider", havingValue = "test", matchIfMissing = true)
public class TestEmailSender implements EmailSender {
    public record SentEmail(String to, String subject, String text) {}

    private final List<SentEmail> sent = Collections.synchronizedList(new ArrayList<>());

    @Override
    public void send(String to, String subject, String text) {
        sent.add(new SentEmail(to, subject, text));
    }

    public List<SentEmail> getSentEmails() {
        return List.copyOf(sent);
    }

    public void clear() {
        sent.clear();
    }
}
