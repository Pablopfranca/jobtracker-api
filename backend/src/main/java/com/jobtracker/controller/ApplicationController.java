package com.jobtracker.controller;

import com.jobtracker.dto.ApplicationHistoryResponse;
import com.jobtracker.dto.ApplicationNoteRequest;
import com.jobtracker.dto.ApplicationNoteResponse;
import com.jobtracker.dto.ApplicationRequest;
import com.jobtracker.dto.ApplicationResponse;
import com.jobtracker.dto.ApplicationResumeFileResponse;
import com.jobtracker.dto.ApplicationStageChange;
import com.jobtracker.service.ApplicationService;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/applications")
public class ApplicationController {
    private final ApplicationService service;

    public ApplicationController(ApplicationService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ApplicationResponse> create(
            @Valid @RequestBody ApplicationRequest r, Authentication a) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(r, a.getName()));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<ApplicationResponse> createWithResume(
            @Valid @RequestPart("application") ApplicationRequest request,
            @RequestPart("resume") MultipartFile file,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.createWithResume(request, file, authentication.getName()));
    }

    @PutMapping(value = "/{id}/resume", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ApplicationResumeFileResponse uploadResume(
            @PathVariable Long id,
            @RequestPart("resume") MultipartFile file,
            Authentication authentication) {
        return service.saveResume(id, file, authentication.getName());
    }

    @GetMapping("/{id}/resume/metadata")
    ResponseEntity<ApplicationResumeFileResponse> resumeMetadata(
            @PathVariable Long id, Authentication authentication) {
        var metadata = service.resumeMetadata(id, authentication.getName());
        return metadata == null
                ? ResponseEntity.noContent().build()
                : ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(metadata);
    }

    @GetMapping("/{id}/resume")
    ResponseEntity<byte[]> resume(@PathVariable Long id, Authentication authentication) {
        var file = service.resumeFile(id, authentication.getName());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PDF)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline()
                                .filename(file.getFileName(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(file.getContent());
    }

    @GetMapping
    List<ApplicationResponse> list(Authentication a) {
        return service.list(a.getName());
    }

    @GetMapping("/{id}")
    ApplicationResponse get(@PathVariable Long id, Authentication a) {
        return service.get(id, a.getName());
    }

    @PutMapping("/{id}")
    ApplicationResponse update(
            @PathVariable Long id, @Valid @RequestBody ApplicationRequest r, Authentication a) {
        return service.update(id, r, a.getName());
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@PathVariable Long id, Authentication a) {
        service.delete(id, a.getName());
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/stage")
    ApplicationResponse changeStage(
            @PathVariable Long id, @Valid @RequestBody ApplicationStageChange r, Authentication a) {
        return service.changeStage(id, r, a.getName());
    }

    @GetMapping("/{id}/history")
    List<ApplicationHistoryResponse> history(@PathVariable Long id, Authentication a) {
        return service.history(id, a.getName());
    }

    @GetMapping("/{id}/notes")
    List<ApplicationNoteResponse> notes(@PathVariable Long id, Authentication a) {
        return service.listNotes(id, a.getName());
    }

    @PostMapping("/{id}/notes")
    ResponseEntity<ApplicationNoteResponse> addNote(
            @PathVariable Long id, @Valid @RequestBody ApplicationNoteRequest r, Authentication a) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addNote(id, r, a.getName()));
    }

    @PutMapping("/{id}/notes/{noteId}")
    ApplicationNoteResponse updateNote(
            @PathVariable Long id,
            @PathVariable Long noteId,
            @Valid @RequestBody ApplicationNoteRequest r,
            Authentication a) {
        return service.updateNote(id, noteId, r, a.getName());
    }

    @DeleteMapping("/{id}/notes/{noteId}")
    ResponseEntity<Void> deleteNote(
            @PathVariable Long id, @PathVariable Long noteId, Authentication a) {
        service.deleteNote(id, noteId, a.getName());
        return ResponseEntity.noContent().build();
    }
}
