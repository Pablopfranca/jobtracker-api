package com.jobtracker.controller;

import com.jobtracker.dto.StageReorderRequest;
import com.jobtracker.dto.StageRequest;
import com.jobtracker.dto.StageResponse;
import com.jobtracker.service.StageService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/stages")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class AdminStageController {
    private final StageService service;

    public AdminStageController(StageService service) {
        this.service = service;
    }

    @GetMapping
    List<StageResponse> list() {
        return service.adminList();
    }

    @PutMapping("/{id}")
    StageResponse update(@PathVariable Long id, @Valid @RequestBody StageRequest request) {
        return service.update(id, request);
    }

    @PatchMapping("/{id}/deactivate")
    ResponseEntity<Void> deactivate(@PathVariable Long id) {
        service.deactivate(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/activate")
    ResponseEntity<Void> activate(@PathVariable Long id) {
        service.activate(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/reorder")
    ResponseEntity<Void> reorder(@RequestBody StageReorderRequest request) {
        service.reorder(request);
        return ResponseEntity.noContent().build();
    }
}
