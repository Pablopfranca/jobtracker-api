package com.jobtracker.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.*;
import java.time.LocalDate;

public record ResumeEducationRequest(
        @NotBlank @Size(max = 180) String institution,
        @NotBlank @Size(max = 180) String course,
        @NotBlank
                @Pattern(
                        regexp =
                                "Ensino fundamental|Ensino médio|Técnico|Graduação|Especialização|Mestrado|Doutorado|Curso livre")
                String level,
        @NotBlank @Pattern(regexp = "Em andamento|Concluído|Interrompido") String status,
        @NotNull LocalDate startDate,
        LocalDate endDate) {
    @JsonIgnore
    @AssertTrue(
            message =
                    "Informe um período válido para a formação: término igual ou posterior ao início; em andamento sem término.")
    public boolean isPeriodValid() {
        return startDate != null
                && ("Em andamento".equals(status)
                        ? endDate == null
                        : endDate != null && !endDate.isBefore(startDate));
    }
}
