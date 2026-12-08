package com.jobtracker.repository;

import com.jobtracker.entity.PasswordResetToken;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query(
            "select token from PasswordResetToken token where token.tokenHash = :tokenHash")
    Optional<PasswordResetToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    long countByUserIdAndCreatedAtAfter(Long userId, LocalDateTime createdAfter);

    List<PasswordResetToken> findByUserIdAndUsedAtIsNull(Long userId);

    List<PasswordResetToken> findByUserId(Long userId);

    void deleteByExpiresAtBefore(LocalDateTime cutoff);
}
