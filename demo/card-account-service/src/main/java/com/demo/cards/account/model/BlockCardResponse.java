package com.demo.cards.account.model;

import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

public record BlockCardResponse(@NotNull String cardId, @NotNull CardStatus status, @NotNull OffsetDateTime blockedAt) {
}
