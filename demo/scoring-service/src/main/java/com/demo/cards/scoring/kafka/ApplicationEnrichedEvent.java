package com.demo.cards.scoring.kafka;

import jakarta.validation.constraints.NotNull;

/** The part of an enriched application scoring reads. */
public record ApplicationEnrichedEvent(
        @NotNull String applicationId,
        @NotNull String productCode,
        @NotNull Long requestedLimit,
        @NotNull String currency,
        @NotNull String branchCode,
        @NotNull Applicant applicant) {
}
