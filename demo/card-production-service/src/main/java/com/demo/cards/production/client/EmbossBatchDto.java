package com.demo.cards.production.client;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/** The part of an embossing batch this service reads. */
public record EmbossBatchDto(@NotNull String batchId, @NotNull BatchStatus status, @NotNull Integer cardCount,
                             @NotNull List<EmbossBatchCardDto> cards) {
}
