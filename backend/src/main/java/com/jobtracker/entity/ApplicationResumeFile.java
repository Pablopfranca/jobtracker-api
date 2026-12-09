package com.jobtracker.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "application_resume_files")
public class ApplicationResumeFile {
    @Id private Long applicationId;

    @Column(nullable = false, length = 180)
    private String fileName;

    @Column(nullable = false)
    private byte[] content;

    @Column(nullable = false)
    private LocalDateTime uploadedAt;

    protected ApplicationResumeFile() {}

    public ApplicationResumeFile(Long applicationId, String fileName, byte[] content) {
        this.applicationId = applicationId;
        this.fileName = fileName;
        this.content = content;
        this.uploadedAt = LocalDateTime.now();
    }

    public Long getApplicationId() {
        return applicationId;
    }

    public String getFileName() {
        return fileName;
    }

    public byte[] getContent() {
        return content;
    }

    public LocalDateTime getUploadedAt() {
        return uploadedAt;
    }
}
