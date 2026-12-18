package com.demo.cards.production.kafka;

import jakarta.validation.constraints.NotNull;

/** The part of an emboss-file-ready event this service reads. */
public record EmbossFileReadyEvent(@NotNull String batchId, @NotNull String fileName, @NotNull Integer cardCount,
                                   @NotNull String plasticDesignCode, @NotNull String branchCode) {
}
