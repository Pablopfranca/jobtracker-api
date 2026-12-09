package com.jobtracker.dto;

import jakarta.validation.constraints.*;

public record ResumeSkillRequest(
        @NotBlank @Size(max = 120) String name,
        @NotNull @Pattern(regexp = "|Técnica|Comportamental|Ferramenta|Outra") String category,
        @NotNull @Pattern(regexp = "|Básico|Intermediário|Avançado|Especialista") String level) {
    public ResumeSkillRequest {
        category = category == null ? "" : category;
        level = level == null ? "" : level;
    }
}
