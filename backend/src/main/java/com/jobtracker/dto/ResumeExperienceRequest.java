package com.jobtracker.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.*;
import java.time.LocalDate;

public record ResumeExperienceRequest(
        @NotBlank @Size(max = 180) String company,
        @NotBlank @Size(max = 180) String role,
        @NotNull LocalDate startDate,
        LocalDate endDate,
        boolean current,
        @NotNull @Size(max = 6000) String description) {
    @JsonIgnore
    @AssertTrue(
            message =
                    "Informe um período válido: término igual ou posterior ao início, ou trabalho atual sem término.")
    public boolean isPeriodValid() {
        return startDate != null
                && (current ? endDate == null : endDate != null && !endDate.isBefore(startDate));
    }
}
