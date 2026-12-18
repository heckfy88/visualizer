package com.demo.cards.enrichment.kafka;

import jakarta.validation.constraints.NotNull;

/** The part of a submitted application this service reads. */
public record ApplicationSubmittedEvent(@NotNull String applicationId, String productCode) {
}
