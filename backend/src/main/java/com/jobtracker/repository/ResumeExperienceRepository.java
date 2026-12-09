package com.jobtracker.repository;

import com.jobtracker.entity.ResumeExperience;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ResumeExperienceRepository extends JpaRepository<ResumeExperience, Long> {
    List<ResumeExperience> findByResumeVersionIdOrderByPositionAsc(Long versionId);

    void deleteByResumeVersionId(Long versionId);
}
