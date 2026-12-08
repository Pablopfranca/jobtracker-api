package com.jobtracker.repository;

import com.jobtracker.entity.ApplicationNote;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NoteRepository extends JpaRepository<ApplicationNote, Long> {
    Optional<ApplicationNote> findByIdAndApplicationId(Long id, Long applicationId);

    List<ApplicationNote> findByApplicationIdOrderByCreatedAtDesc(Long applicationId);

    List<ApplicationNote> findByApplicationId(Long applicationId);

    List<ApplicationNote> findByApplicationUserId(Long userId);
}
