package com.demo.cards.account.kafka;

import com.demo.cards.account.model.BlockReason;
import com.demo.cards.account.model.CardStatus;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

public record CardStatusChangedEvent(@NotNull String cardId, @NotNull String clientId, @NotNull CardStatus status,
                                     BlockReason reason, @NotNull OffsetDateTime changedAt) {
}
