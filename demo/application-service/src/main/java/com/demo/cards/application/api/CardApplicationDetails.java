package com.demo.cards.application.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.OffsetDateTime;

@Schema(description = "Full application, for internal processing")
public record CardApplicationDetails(
        @NotNull String applicationId,
        @Schema(description = "Passport series and number", example = "4510 123456")
        @NotNull @Pattern(regexp = "^\\d{4} \\d{6}$") String passportNumber,
        @NotNull @Pattern(regexp = "^[A-Z0-9_]{3,20}$") String productCode,
        @NotNull @Min(0) @Max(3_000_000) Long requestedLimit,
        @NotNull @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @NotNull @Pattern(regexp = "^\\d{4}$") String branchCode,
        @NotNull Channel channel,
        @NotNull ApplicationStatus status,
        @NotNull OffsetDateTime submittedAt) {
}
