package com.demo.cards.application.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

public record ApplicationCreatedResponse(
        @Schema(description = "Application id", example = "b3f1c2e4-0d55-4c51-9a8e-2f1f4a4c9e10")
        @NotNull String applicationId,
        @NotNull ApplicationStatus status,
        @NotNull OffsetDateTime submittedAt) {
}
