package com.jobtracker.dto;

import jakarta.validation.constraints.NotBlank;

public record EmailChangeConfirmRequest(@NotBlank String token) {}
