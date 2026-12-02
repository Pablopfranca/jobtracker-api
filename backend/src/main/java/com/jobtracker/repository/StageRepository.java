package com.jobtracker.repository;

import com.jobtracker.entity.ApplicationStage;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StageRepository extends JpaRepository<ApplicationStage, Long> {
    List<ApplicationStage> findBySystemKeyIsNotNullAndIsActiveTrueOrderByPositionAscIdAsc();

    List<ApplicationStage> findBySystemKeyIsNotNullOrderByPositionAscIdAsc();

    Optional<ApplicationStage> findBySystemKey(String systemKey);

    boolean existsBySystemKeyIsNotNullAndNameIgnoreCaseAndIdNot(String name, Long id);
}
