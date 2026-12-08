package com.jobtracker.dto;

import jakarta.validation.constraints.NotBlank;

public record AccountDeletionCancelRequest(@NotBlank String token) {}
