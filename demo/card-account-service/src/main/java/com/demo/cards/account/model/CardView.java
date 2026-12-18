package com.demo.cards.account.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record CardView(
        @NotNull String cardId,
        @NotNull String accountId,
        @Schema(description = "PAN with the middle digits hidden", example = "4276 38** **** 1234") String maskedPan,
        @NotNull CardStatus status,
        @NotNull String productCode,
        @Schema(example = "12/29") @Pattern(regexp = "^(0[1-9]|1[0-2])/\\d{2}$") String expiryDate) {
}
