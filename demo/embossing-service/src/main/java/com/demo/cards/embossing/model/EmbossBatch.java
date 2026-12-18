package com.demo.cards.embossing.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;
import java.util.List;

@Schema(description = "A batch of cards embossed together")
public record EmbossBatch(
        @Schema(example = "B-20261218-01") @NotNull String batchId,
        @NotNull BatchStatus status,
        @NotNull OffsetDateTime createdAt,
        @NotNull @Min(0) Integer cardCount,
        @NotNull @Valid List<EmbossBatchCard> cards) {
}
