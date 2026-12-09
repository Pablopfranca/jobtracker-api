package com.jobtracker.entity;

import com.jobtracker.dto.ResumeProjectRequest;
import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "resume_projects")
public class ResumeProject {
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
    private String name;

    @Column(nullable = false, length = 30)
    private String type;

    @Column(nullable = false, length = 180)
    private String organization;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false, length = 500)
    private String url;

    @Column(name = "reference_date")
    private LocalDate date;

    protected ResumeProject() {}

    public ResumeProject(
            User user, ResumeVersion version, int position, ResumeProjectRequest data) {
        this.user = user;
        resumeVersion = version;
        this.position = position;
        name = data.name();
        type = data.type();
        organization = data.organization();
        description = data.description();
        url = data.url();
        date = data.date();
    }

    public ResumeProjectRequest content() {
        return new ResumeProjectRequest(name, type, organization, description, url, date);
    }
}
