package com.jobtracker.repository;

import com.jobtracker.entity.User;
import com.jobtracker.enums.UserRole;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);

    Optional<User> findByDeletionCancelHash(String deletionCancelHash);

    List<User> findByDeletionRequestedAtBefore(LocalDateTime cutoff);

    long countByRoleAndDeletionRequestedAtIsNull(UserRole role);
}
