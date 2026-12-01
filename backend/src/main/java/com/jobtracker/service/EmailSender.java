package com.jobtracker.service;

public interface EmailSender {
    void send(String to, String subject, String text);
}
