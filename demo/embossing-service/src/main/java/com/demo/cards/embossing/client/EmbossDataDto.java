package com.demo.cards.embossing.client;

import jakarta.validation.constraints.NotNull;

public record EmbossDataDto(@NotNull String cardId, @NotNull String pan, @NotNull String cardholderName,
                            @NotNull String expiryDate, @NotNull String productCode, @NotNull String branchCode) {
}
