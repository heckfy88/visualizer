package com.demo.cards.enrichment.client;

import jakarta.validation.constraints.NotNull;

/** The part of an application this service reads. */
public record ApplicationDto(
        @NotNull String applicationId,
        @NotNull String passportNumber,
        @NotNull String productCode,
        @NotNull Long requestedLimit,
        @NotNull String currency,
        @NotNull String branchCode,
        Channel channel) {
}
