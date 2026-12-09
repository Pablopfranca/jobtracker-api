package com.jobtracker.repository;

import com.jobtracker.entity.ResumeSkill;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ResumeSkillRepository extends JpaRepository<ResumeSkill, Long> {
    List<ResumeSkill> findByResumeVersionIdOrderByPositionAsc(Long versionId);

    void deleteByResumeVersionId(Long versionId);
}
