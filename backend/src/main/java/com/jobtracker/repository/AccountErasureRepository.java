package com.jobtracker.repository;

import com.jobtracker.entity.AccountErasure;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountErasureRepository extends JpaRepository<AccountErasure, Long> {
    void deleteByErasedAtBefore(LocalDateTime cutoff);
}
