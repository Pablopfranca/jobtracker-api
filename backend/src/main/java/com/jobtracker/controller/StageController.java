package com.jobtracker.controller;

import com.jobtracker.dto.StageResponse;
import com.jobtracker.service.StageService;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/stages")
public class StageController {
    private final StageService service;

    public StageController(StageService service) {
        this.service = service;
    }

    @GetMapping
    List<StageResponse> list() {
        return service.list();
    }

    @GetMapping("/{id}")
    StageResponse get(@PathVariable Long id) {
        return service.get(id);
    }
}
