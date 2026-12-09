package com.jobtracker.entity;

import com.jobtracker.dto.ResumeExperienceRequest;
import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "resume_experiences")
public class ResumeExperience {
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

    @Column(nullable = false, length = 180)
    private String company;

    @Column(nullable = false, length = 180)
    private String role;

    @Column(nullable = false)
    private LocalDate startDate;

    private LocalDate endDate;

    @Column(nullable = false)
    private boolean current;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    protected ResumeExperience() {}

    public ResumeExperience(
            User user, ResumeVersion version, int position, ResumeExperienceRequest data) {
        this.user = user;
        this.resumeVersion = version;
        this.position = position;
        company = data.company();
        role = data.role();
        startDate = data.startDate();
        endDate = data.endDate();
        current = data.current();
        description = data.description();
    }

    public ResumeExperienceRequest content() {
        return new ResumeExperienceRequest(company, role, startDate, endDate, current, description);
    }
}
