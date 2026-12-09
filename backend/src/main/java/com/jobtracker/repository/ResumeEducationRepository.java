package com.jobtracker.repository;

import com.jobtracker.entity.ResumeEducation;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ResumeEducationRepository extends JpaRepository<ResumeEducation, Long> {
    List<ResumeEducation> findByResumeVersionIdOrderByPositionAsc(Long versionId);

    void deleteByResumeVersionId(Long versionId);
}
