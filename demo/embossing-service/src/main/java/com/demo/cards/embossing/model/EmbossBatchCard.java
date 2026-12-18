package com.demo.cards.embossing.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record EmbossBatchCard(
        @NotBlank String cardId,
        @NotBlank String productCode,
        @Schema(example = "PD-101") @NotBlank @Pattern(regexp = "^PD-\\d{3}$") String plasticDesignCode,
        @NotBlank String branchCode) {
}
