package com.demo.cards.application.client;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** The part of a product model this service reads. */
public record ProductModelDto(
        @NotNull String code,
        String name,
        @Schema(description = "Smallest credit limit of the product") Long creditLimitMin,
        @Schema(description = "Largest credit limit of the product") Long creditLimitMax,
        String currency) {
}
