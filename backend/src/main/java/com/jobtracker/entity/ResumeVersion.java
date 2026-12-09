package com.jobtracker.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "resume_versions")
public class ResumeVersion {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 100)
    private String name;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String pdf;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String docx;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime approvedAt;

    protected ResumeVersion() {}

    public ResumeVersion(User user, String content, byte[] pdf, byte[] docx) {
        this.user = user;
        this.content = content;
        this.pdf = java.util.Base64.getEncoder().encodeToString(pdf);
        this.docx = java.util.Base64.getEncoder().encodeToString(docx);
        createdAt = LocalDateTime.now();
        approvedAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getContent() {
        return content;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getApprovedAt() {
        return approvedAt;
    }

    public void approve() {
        if (approvedAt == null) approvedAt = LocalDateTime.now();
    }

    public void replaceContent(String content, byte[] pdf, byte[] docx) {
        this.content = content;
        this.pdf = java.util.Base64.getEncoder().encodeToString(pdf);
        this.docx = java.util.Base64.getEncoder().encodeToString(docx);
        approvedAt = LocalDateTime.now();
    }

    public byte[] file(String format) {
        return java.util.Base64.getDecoder().decode(format.equals("pdf") ? pdf : docx);
    }
}
