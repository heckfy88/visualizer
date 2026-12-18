package com.demo.cards.application.kafka;

import jakarta.validation.constraints.NotNull;

/** The part of a scoring decision this service reads. */
public record DecisionEvent(@NotNull String applicationId, @NotNull Decision decision, Long approvedLimit) {
}
