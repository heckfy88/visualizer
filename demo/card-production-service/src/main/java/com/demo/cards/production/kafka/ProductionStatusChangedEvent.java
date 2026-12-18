package com.demo.cards.production.kafka;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

@Schema(description = "The vendor moved an order to a new production status")
public record ProductionStatusChangedEvent(
        @NotNull String orderId,
        @NotNull String batchId,
        @NotNull ProductionStatus status,
        Integer cardCount,
        @NotNull OffsetDateTime changedAt) {
}
