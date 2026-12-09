package com.jobtracker.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.time.LocalDate;

public record ResumeProjectRequest(
        @NotBlank @Size(max = 180) String name,
        @NotBlank @Pattern(regexp = "Projeto|Certificação") String type,
        @Size(max = 180) String organization,
        @Size(max = 6000) String description,
        @Size(max = 500) String url,
        LocalDate date) {
    public ResumeProjectRequest {
        organization = organization == null ? "" : organization;
        description = description == null ? "" : description;
        url = url == null ? "" : url;
    }

    @JsonIgnore
    @AssertTrue(
            message =
                    "Informe um link completo com http:// ou https:// para o projeto ou certificação.")
    public boolean isUrlValid() {
        if (url.isEmpty()) return true;
        try {
            var uri = URI.create(url);
            return ("https".equalsIgnoreCase(uri.getScheme())
                            || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
