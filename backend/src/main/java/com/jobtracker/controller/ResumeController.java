package com.jobtracker.controller;

import com.jobtracker.dto.ResumeContent;
import com.jobtracker.service.ResumeService;
import com.jobtracker.service.ResumeTemplates;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/resumes")
public class ResumeController {
    private final ResumeService service;

    public ResumeController(ResumeService service) {
        this.service = service;
    }

    @GetMapping
    public List<ResumeService.Version> list(Authentication auth) {
        return service.list(auth.getName());
    }

    @PostMapping
    public ResponseEntity<ResumeService.Version> create(
            @Valid @RequestBody ResumeContent content,
            @RequestParam(required = false) String name,
            Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.create(content, auth.getName(), name));
    }

    @GetMapping("/templates")
    public List<ResumeTemplates.Template> templates() {
        return service.templates();
    }

    @PutMapping("/{id}")
    public ResumeService.Version update(
            @PathVariable Long id,
            @Valid @RequestBody ResumeContent content,
            @RequestParam(required = false) String name,
            Authentication auth) {
        return service.update(id, content, auth.getName(), name);
    }

    @PostMapping("/{id}/approve")
    public ResumeService.Version approve(@PathVariable Long id, Authentication auth) {
        return service.approve(id, auth.getName());
    }

    @GetMapping("/{id}/preview")
    public ResponseEntity<byte[]> preview(
            @PathVariable Long id,
            @RequestParam(required = false) String template,
            Authentication auth) {
        return response(id, "pdf", true, template, auth);
    }

    @GetMapping("/{id}/export/{format}")
    public ResponseEntity<byte[]> export(
            @PathVariable Long id,
            @PathVariable String format,
            @RequestParam(required = false) String template,
            Authentication auth) {
        return response(id, format, false, template, auth);
    }

    private ResponseEntity<byte[]> response(
            Long id, String format, boolean preview, String template, Authentication auth) {
        byte[] bytes = service.file(id, format, preview, auth.getName(), template);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        (preview ? "inline" : "attachment")
                                + "; filename=curriculo-v"
                                + id
                                + "."
                                + format)
                .header("X-Resume-Version", id.toString())
                .contentType(
                        MediaType.parseMediaType(
                                format.equals("pdf")
                                        ? "application/pdf"
                                        : "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                .body(bytes);
    }
}
