package com.jobtracker.entity;

import com.jobtracker.dto.ResumeEducationRequest;
import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "resume_educations")
public class ResumeEducation {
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
    private String institution;

    @Column(nullable = false, length = 180)
    private String course;

    @Column(nullable = false, length = 30)
    private String level;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(nullable = false)
    private LocalDate startDate;

    private LocalDate endDate;

    protected ResumeEducation() {}

    public ResumeEducation(
            User user, ResumeVersion version, int position, ResumeEducationRequest data) {
        this.user = user;
        resumeVersion = version;
        this.position = position;
        institution = data.institution();
        course = data.course();
        level = data.level();
        status = data.status();
        startDate = data.startDate();
        endDate = data.endDate();
    }

    public ResumeEducationRequest content() {
        return new ResumeEducationRequest(institution, course, level, status, startDate, endDate);
    }
}
