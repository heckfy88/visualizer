package com.demo.cards.production.client;

import jakarta.validation.constraints.NotNull;

public record EmbossBatchCardDto(@NotNull String cardId, @NotNull String plasticDesignCode, @NotNull String branchCode) {
}
