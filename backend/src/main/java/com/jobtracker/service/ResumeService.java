package com.jobtracker.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobtracker.dto.ResumeContent;
import com.jobtracker.entity.ResumeEducation;
import com.jobtracker.entity.ResumeExperience;
import com.jobtracker.entity.ResumeLanguage;
import com.jobtracker.entity.ResumeProject;
import com.jobtracker.entity.ResumeSkill;
import com.jobtracker.entity.ResumeVersion;
import com.jobtracker.repository.*;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ResumeService {
    private final ResumeVersionRepository versions;
    private final UserRepository users;
    private final ObjectMapper mapper;
    private final ResumeRenderer renderer;
    private final ResumeTemplates templates;
    private final ResumeExperienceRepository experiences;
    private final ResumeEducationRepository educations;
    private final ResumeSkillRepository skills;
    private final ResumeLanguageRepository languages;
    private final ResumeProjectRepository projects;

    public record Version(
            Long id,
            String name,
            ResumeContent content,
            LocalDateTime createdAt,
            LocalDateTime approvedAt) {}

    public ResumeService(
            ResumeVersionRepository versions,
            UserRepository users,
            ObjectMapper mapper,
            ResumeRenderer renderer,
            ResumeTemplates templates,
            ResumeExperienceRepository experiences,
            ResumeEducationRepository educations,
            ResumeSkillRepository skills,
            ResumeLanguageRepository languages,
            ResumeProjectRepository projects) {
        this.versions = versions;
        this.users = users;
        this.mapper = mapper;
        this.renderer = renderer;
        this.templates = templates;
        this.experiences = experiences;
        this.educations = educations;
        this.skills = skills;
        this.languages = languages;
        this.projects = projects;
    }

    private Long userId(String email) {
        return users.findByEmailIgnoreCase(email).orElseThrow().getId();
    }

    private ResumeVersion own(Long id, String email) {
        return versions.findByIdAndUserId(id, userId(email))
                .orElseThrow(
                        () -> new NoSuchElementException("Versão do currículo não encontrada."));
    }

    private Version dto(ResumeVersion version) {
        try {
            return new Version(
                    version.getId(),
                    version.getName(),
                    mapper.readValue(version.getContent(), ResumeContent.class)
                            .withItems(
                                    experiences
                                            .findByResumeVersionIdOrderByPositionAsc(
                                                    version.getId())
                                            .stream()
                                            .map(ResumeExperience::content)
                                            .toList(),
                                    educations
                                            .findByResumeVersionIdOrderByPositionAsc(
                                                    version.getId())
                                            .stream()
                                            .map(ResumeEducation::content)
                                            .toList(),
                                    skills
                                            .findByResumeVersionIdOrderByPositionAsc(
                                                    version.getId())
                                            .stream()
                                            .map(ResumeSkill::content)
                                            .toList(),
                                    languages
                                            .findByResumeVersionIdOrderByPositionAsc(
                                                    version.getId())
                                            .stream()
                                            .map(ResumeLanguage::content)
                                            .toList(),
                                    projects
                                            .findByResumeVersionIdOrderByPositionAsc(
                                                    version.getId())
                                            .stream()
                                            .map(ResumeProject::content)
                                            .toList()),
                    version.getCreatedAt(),
                    version.getApprovedAt());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Não foi possível ler o currículo.", e);
        }
    }

    @Transactional(readOnly = true)
    public List<Version> list(String email) {
        return versions.findByUserIdOrderByIdDesc(userId(email)).stream().map(this::dto).toList();
    }

    @Transactional
    public Version create(ResumeContent content, String email) {
        return create(content, email, null);
    }

    @Transactional
    public Version create(ResumeContent content, String email, String name) {
        return persist(content, email, name, null);
    }

    @Transactional
    public Version update(Long id, ResumeContent content, String email, String name) {
        return persist(content, email, name, Objects.requireNonNull(id));
    }

    private Version persist(ResumeContent content, String email, String name, Long id) {
        String versionName = name == null ? null : name.strip();
        if (versionName != null && versionName.length() > 100)
            throw new IllegalArgumentException("O nome da versão deve ter até 100 caracteres.");
        var user = users.findByEmailIgnoreCase(email).orElseThrow();
        var existing = id == null ? null : own(id, email);
        var files = renderer.render(content);
        try {
            var json =
                    mapper.writeValueAsString(
                            content.withItems(
                                    List.of(), List.of(), List.of(), List.of(), List.of()));
            ResumeVersion version;
            if (existing == null) {
                version = versions.save(new ResumeVersion(user, json, files.pdf(), files.docx()));
            } else {
                version = existing;
                version.replaceContent(json, files.pdf(), files.docx());
                experiences.deleteByResumeVersionId(id);
                educations.deleteByResumeVersionId(id);
                skills.deleteByResumeVersionId(id);
                languages.deleteByResumeVersionId(id);
                projects.deleteByResumeVersionId(id);
                // Apply removals before reusing the unique positions within this version.
                versions.flush();
            }
            version.setName(versionName == null || versionName.isBlank() ? null : versionName);
            for (int position = 0; position < content.experiences().size(); position++) {
                experiences.save(
                        new ResumeExperience(
                                user, version, position, content.experiences().get(position)));
            }
            for (int position = 0; position < content.educations().size(); position++) {
                educations.save(
                        new ResumeEducation(
                                user, version, position, content.educations().get(position)));
            }
            for (int position = 0; position < content.skills().size(); position++) {
                skills.save(
                        new ResumeSkill(user, version, position, content.skills().get(position)));
            }
            for (int position = 0; position < content.languages().size(); position++) {
                languages.save(
                        new ResumeLanguage(
                                user, version, position, content.languages().get(position)));
            }
            for (int position = 0; position < content.projects().size(); position++) {
                projects.save(
                        new ResumeProject(
                                user, version, position, content.projects().get(position)));
            }
            return dto(version);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Não foi possível salvar o currículo.", e);
        }
    }

    @Transactional
    public Version approve(Long id, String email) {
        var version = own(id, email);
        version.approve();
        return dto(version);
    }

    @Transactional(readOnly = true)
    public byte[] file(Long id, String format, boolean preview, String email) {
        return file(id, format, preview, email, null);
    }

    public List<ResumeTemplates.Template> templates() {
        return templates.list();
    }

    @Transactional(readOnly = true)
    public byte[] file(Long id, String format, boolean preview, String email, String template) {
        if (!Set.of("pdf", "docx").contains(format))
            throw new IllegalArgumentException("Formato inválido.");
        var version = own(id, email);
        if (!preview && version.getApprovedAt() == null)
            throw new IllegalStateException(
                    "Revise a prévia e aprove esta versão antes de exportar.");
        if (template == null) return version.file(format);
        var files = renderer.render(dto(version).content(), templates.layout(template));
        return format.equals("pdf") ? files.pdf() : files.docx();
    }
}
