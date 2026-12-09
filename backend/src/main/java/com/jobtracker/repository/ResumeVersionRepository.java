package com.jobtracker.repository;

import com.jobtracker.entity.ResumeVersion;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ResumeVersionRepository extends JpaRepository<ResumeVersion, Long> {
    List<ResumeVersion> findByUserIdOrderByIdDesc(Long userId);

    Optional<ResumeVersion> findByIdAndUserId(Long id, Long userId);
}
