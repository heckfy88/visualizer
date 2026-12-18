package com.demo.cards.scoring.kafka;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

@Schema(description = "The scoring decision on an application")
public record DecisionEvent(
        @NotNull String applicationId,
        @NotNull String clientId,
        @NotNull String productCode,
        @NotNull Decision decision,
        @Schema(description = "Approved credit limit, 0 when declined") @NotNull @Min(0) Long approvedLimit,
        @NotNull String currency,
        @NotNull String branchCode,
        @NotNull OffsetDateTime decidedAt) {
}
