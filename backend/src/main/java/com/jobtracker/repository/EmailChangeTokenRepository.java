package com.jobtracker.repository;

import com.jobtracker.entity.EmailChangeToken;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;

public interface EmailChangeTokenRepository extends JpaRepository<EmailChangeToken, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query(
            "select token from EmailChangeToken token where token.tokenHash = :tokenHash")
    Optional<EmailChangeToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    long countByUserIdAndCreatedAtAfter(Long userId, LocalDateTime createdAfter);

    List<EmailChangeToken> findByUserIdAndUsedAtIsNull(Long userId);

    List<EmailChangeToken> findByUserId(Long userId);

    void deleteByExpiresAtBefore(LocalDateTime cutoff);
}
