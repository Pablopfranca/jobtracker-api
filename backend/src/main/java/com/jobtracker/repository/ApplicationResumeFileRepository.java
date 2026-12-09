package com.jobtracker.repository;

import com.jobtracker.entity.ApplicationResumeFile;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApplicationResumeFileRepository
        extends JpaRepository<ApplicationResumeFile, Long> {
    List<ApplicationResumeFile> findByApplicationIdIn(List<Long> applicationIds);
}
