package com.demo.cards.account.kafka;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

@Schema(description = "A card account was opened and a card issued on it")
public record AccountOpenedEvent(
        @NotNull String accountId,
        @NotNull String cardId,
        @NotNull String applicationId,
        @NotNull String clientId,
        @NotNull String productCode,
        @NotNull String branchCode,
        @NotNull OffsetDateTime openedAt) {
}
