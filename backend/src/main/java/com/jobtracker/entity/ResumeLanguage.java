package com.jobtracker.entity;

import com.jobtracker.dto.ResumeLanguageRequest;
import jakarta.persistence.*;

@Entity
@Table(name = "resume_languages")
public class ResumeLanguage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "resume_version_id", nullable = false)
    private ResumeVersion resumeVersion;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 30)
    private String proficiency;

    protected ResumeLanguage() {}

    public ResumeLanguage(
            User user, ResumeVersion version, int position, ResumeLanguageRequest data) {
        this.user = user;
        resumeVersion = version;
        this.position = position;
        name = data.name();
        proficiency = data.proficiency();
    }

    public ResumeLanguageRequest content() {
        return new ResumeLanguageRequest(name, proficiency);
    }
}
