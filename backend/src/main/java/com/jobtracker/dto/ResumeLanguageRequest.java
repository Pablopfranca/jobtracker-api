package com.jobtracker.dto;

import jakarta.validation.constraints.*;

public record ResumeLanguageRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Pattern(regexp = "Básico|Intermediário|Avançado|Fluente|Nativo")
                String proficiency) {}
