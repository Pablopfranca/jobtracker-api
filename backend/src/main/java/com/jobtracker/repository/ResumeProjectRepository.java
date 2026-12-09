package com.jobtracker.repository;

import com.jobtracker.entity.ResumeProject;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ResumeProjectRepository extends JpaRepository<ResumeProject, Long> {
    List<ResumeProject> findByResumeVersionIdOrderByPositionAsc(Long versionId);

    void deleteByResumeVersionId(Long versionId);
}
