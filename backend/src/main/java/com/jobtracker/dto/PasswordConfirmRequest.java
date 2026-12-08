package com.jobtracker.dto;

import jakarta.validation.constraints.NotBlank;

public record PasswordConfirmRequest(@NotBlank String password) {}
