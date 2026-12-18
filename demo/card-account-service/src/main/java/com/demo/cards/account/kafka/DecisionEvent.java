package com.demo.cards.account.kafka;

import jakarta.validation.constraints.NotNull;

/** The part of a scoring decision this service reads. */
public record DecisionEvent(
        @NotNull String applicationId,
        @NotNull String clientId,
        @NotNull String productCode,
        @NotNull Decision decision,
        @NotNull Long approvedLimit,
        @NotNull String currency,
        @NotNull String branchCode) {
}
