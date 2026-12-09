package com.jobtracker.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public record ResumeContent(
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Email @Size(max = 180) String email,
        @NotNull @Size(max = 150) String phone,
        @NotNull @Size(max = 200) String location,
        @NotNull @Size(max = 8) List<@NotBlank @Size(max = 500) String> links,
        @NotNull @Size(max = 6) List<@NotNull @Valid Section> sections,
        @Size(max = 30) List<@NotNull @Valid ResumeExperienceRequest> experiences,
        @Size(max = 30) List<@NotNull @Valid ResumeEducationRequest> educations,
        @Size(max = 100) List<@NotNull @Valid ResumeSkillRequest> skills,
        @Size(max = 30) List<@NotNull @Valid ResumeLanguageRequest> languages,
        @Size(max = 30) List<@NotNull @Valid ResumeProjectRequest> projects) {
    public ResumeContent {
        experiences = experiences == null ? List.of() : experiences;
        educations = educations == null ? List.of() : educations;
        skills = skills == null ? List.of() : skills;
        languages = languages == null ? List.of() : languages;
        projects = projects == null ? List.of() : projects;
    }

    // Older versions used a single free-text experience section.
    public ResumeContent(
            String name,
            String email,
            String phone,
            String location,
            List<String> links,
            List<Section> sections) {
        this(name, email, phone, location, links, sections, List.of());
    }

    public ResumeContent withExperiences(List<ResumeExperienceRequest> experiences) {
        return withItems(experiences, educations, skills);
    }

    public ResumeContent(
            String name,
            String email,
            String phone,
            String location,
            List<String> links,
            List<Section> sections,
            List<ResumeExperienceRequest> experiences) {
        this(name, email, phone, location, links, sections, experiences, List.of(), List.of());
    }

    public ResumeContent withItems(
            List<ResumeExperienceRequest> experiences,
            List<ResumeEducationRequest> educations,
            List<ResumeSkillRequest> skills) {
        return withItems(experiences, educations, skills, languages, projects);
    }

    public ResumeContent(
            String name,
            String email,
            String phone,
            String location,
            List<String> links,
            List<Section> sections,
            List<ResumeExperienceRequest> experiences,
            List<ResumeEducationRequest> educations,
            List<ResumeSkillRequest> skills) {
        this(
                name,
                email,
                phone,
                location,
                links,
                sections,
                experiences,
                educations,
                skills,
                List.of(),
                List.of());
    }

    public ResumeContent withItems(
            List<ResumeExperienceRequest> experiences,
            List<ResumeEducationRequest> educations,
            List<ResumeSkillRequest> skills,
            List<ResumeLanguageRequest> languages,
            List<ResumeProjectRequest> projects) {
        return new ResumeContent(
                name,
                email,
                phone,
                location,
                links,
                sections,
                experiences,
                educations,
                skills,
                languages,
                projects);
    }

    public record Section(
            @NotBlank
                    @Pattern(
                            regexp =
                                    "Resumo|Experiência profissional|Formação|Habilidades|Idiomas|Projetos e certificações")
                    String title,
            @NotNull @Size(max = 12000) String content,
            boolean pageBreakBefore) {}
}
