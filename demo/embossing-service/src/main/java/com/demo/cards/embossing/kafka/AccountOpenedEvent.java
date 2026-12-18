package com.demo.cards.embossing.kafka;

import jakarta.validation.constraints.NotNull;

/** The part of an account-opened event this service reads. */
public record AccountOpenedEvent(@NotNull String cardId, @NotNull String productCode, @NotNull String branchCode) {
}
