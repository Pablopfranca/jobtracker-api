package com.jobtracker.service;

import com.jobtracker.dto.StageReorderRequest;
import com.jobtracker.dto.StageRequest;
import com.jobtracker.dto.StageResponse;
import com.jobtracker.entity.ApplicationStage;
import com.jobtracker.repository.StageRepository;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class StageService {
    private final StageRepository stages;

    public StageService(StageRepository stages) {
        this.stages = stages;
    }

    private StageResponse dto(ApplicationStage s) {
        return new StageResponse(
                s.getId(), s.getName(), s.getPosition(), s.getColor(), s.isFinal(), s.isActive());
    }

    public List<StageResponse> list() {
        return stages.findBySystemKeyIsNotNullAndIsActiveTrueOrderByPositionAscIdAsc().stream()
                .map(this::dto)
                .toList();
    }

    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<StageResponse> adminList() {
        return stages.findBySystemKeyIsNotNullOrderByPositionAscIdAsc().stream()
                .map(this::dto)
                .toList();
    }

    public StageResponse get(Long id) {
        var stage = catalogStage(id);
        if (!stage.isActive()) throw new NoSuchElementException("Etapa não encontrada.");
        return dto(stage);
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public StageResponse update(Long id, StageRequest r) {
        var stage = catalogStage(id);
        if (stages.existsBySystemKeyIsNotNullAndNameIgnoreCaseAndIdNot(r.name(), id))
            throw new IllegalStateException("Já existe uma etapa com esse nome.");
        if ("WAITING_RESPONSE".equals(stage.getSystemKey()) && (r.position() != 0 || r.isFinal()))
            throw new IllegalArgumentException(
                    "A etapa inicial deve ser a primeira e não pode ser final.");
        if (!"WAITING_RESPONSE".equals(stage.getSystemKey()) && r.position() == 0)
            throw new IllegalArgumentException("A primeira posição é reservada à etapa inicial.");
        if ("CLOSED".equals(stage.getSystemKey()) && !r.isFinal())
            throw new IllegalArgumentException("Encerrada deve ser uma etapa final.");
        var ordered = stages.findBySystemKeyIsNotNullOrderByPositionAscIdAsc();
        if (r.position() >= ordered.size())
            throw new IllegalArgumentException(
                    "A posição deve estar dentro do catálogo de etapas.");
        ordered.remove(stage);
        ordered.add(r.position(), stage);
        for (int index = 0; index < ordered.size(); index++) {
            var item = ordered.get(index);
            item.update(item.getName(), index, item.getColor(), item.isFinal());
        }
        stage.update(r.name(), r.position(), r.color(), r.isFinal());
        return dto(stage);
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public void deactivate(Long id) {
        var stage = catalogStage(id);
        if ("WAITING_RESPONSE".equals(stage.getSystemKey()))
            throw new IllegalStateException("A etapa inicial não pode ser desativada.");
        stage.deactivate();
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public void activate(Long id) {
        catalogStage(id).activate();
    }

    private ApplicationStage catalogStage(Long id) {
        return stages.findById(id)
                .filter(s -> s.getSystemKey() != null)
                .orElseThrow(() -> new NoSuchElementException("Etapa não encontrada."));
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public void reorder(StageReorderRequest r) {
        var list = stages.findBySystemKeyIsNotNullOrderByPositionAscIdAsc();
        if (r.stageIds() == null
                || r.stageIds().size() != list.size()
                || !new HashSet<>(r.stageIds())
                        .equals(
                                list.stream()
                                        .map(ApplicationStage::getId)
                                        .collect(java.util.stream.Collectors.toSet())))
            throw new IllegalArgumentException(
                    "Informe todos os IDs do catálogo de etapas, sem duplicidade.");
        var initial =
                list.stream()
                        .filter(s -> "WAITING_RESPONSE".equals(s.getSystemKey()))
                        .findFirst()
                        .orElseThrow();
        if (!initial.getId().equals(r.stageIds().getFirst()))
            throw new IllegalArgumentException("Aguardando Resposta deve ser a primeira etapa.");
        for (var stage : list) {
            stage.update(
                    stage.getName(),
                    r.stageIds().indexOf(stage.getId()),
                    stage.getColor(),
                    stage.isFinal());
        }
    }
}
