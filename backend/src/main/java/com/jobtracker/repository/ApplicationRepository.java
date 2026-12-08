package com.jobtracker.repository;

import com.jobtracker.entity.JobApplication;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApplicationRepository extends JpaRepository<JobApplication, Long> {
    List<JobApplication> findByUserIdAndDeletedAtIsNullOrderByAppliedAtDesc(Long userId);

    List<JobApplication> findByUserIdOrderByAppliedAtDesc(Long userId);

    List<JobApplication> findByUserId(Long userId);

    List<JobApplication> findByDeletedAtBefore(LocalDateTime cutoff);

    boolean existsByCompanyId(Long companyId);

    long countByUserIdAndDeletedAtIsNull(Long userId);

    long countByUserIdAndDeletedAtIsNullAndStageIsFinal(Long userId, boolean isFinal);
}
