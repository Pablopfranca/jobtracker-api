package com.jobtracker.repository;

import com.jobtracker.entity.ResumeLanguage;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ResumeLanguageRepository extends JpaRepository<ResumeLanguage, Long> {
    List<ResumeLanguage> findByResumeVersionIdOrderByPositionAsc(Long versionId);

    void deleteByResumeVersionId(Long versionId);
}
