package com.demo.cards.account.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(description = "What goes onto the plastic")
public record EmbossData(
        @NotNull String cardId,
        @Schema(description = "Card number", example = "4276380012341234") @NotBlank @Pattern(regexp = "^\\d{16}$") String pan,
        @Schema(description = "Name on the card, Latin capitals", example = "IVAN IVANOV") @NotBlank @Pattern(regexp = "^[A-Z ]{2,26}$") String cardholderName,
        @Schema(example = "12/29") @NotBlank @Pattern(regexp = "^(0[1-9]|1[0-2])/\\d{2}$") String expiryDate,
        @NotBlank String productCode,
        @NotBlank String branchCode) {
}
