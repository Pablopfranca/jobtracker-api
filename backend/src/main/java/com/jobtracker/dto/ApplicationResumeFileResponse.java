package com.jobtracker.dto;

import java.time.LocalDateTime;

public record ApplicationResumeFileResponse(String fileName, long size, LocalDateTime uploadedAt) {}
