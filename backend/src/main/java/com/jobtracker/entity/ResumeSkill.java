package com.jobtracker.entity;

import com.jobtracker.dto.ResumeSkillRequest;
import jakarta.persistence.*;

@Entity
@Table(name = "resume_skills")
public class ResumeSkill {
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

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 30)
    private String category;

    @Column(nullable = false, length = 30)
    private String level;

    protected ResumeSkill() {}

    public ResumeSkill(User user, ResumeVersion version, int position, ResumeSkillRequest data) {
        this.user = user;
        resumeVersion = version;
        this.position = position;
        name = data.name();
        category = data.category();
        level = data.level();
    }

    public ResumeSkillRequest content() {
        return new ResumeSkillRequest(name, category, level);
    }
}
