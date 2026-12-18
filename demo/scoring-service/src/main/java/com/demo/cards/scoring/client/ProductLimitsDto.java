package com.demo.cards.scoring.client;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** The limits of a product, as scoring reads them. */
public record ProductLimitsDto(
        @NotNull String code,
        @Schema(description = "Smallest credit limit") Long creditLimitMin,
        @Schema(description = "Largest credit limit scoring may approve") @NotNull Long maxCreditLimit) {
}
