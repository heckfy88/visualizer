package com.demo.cards.production.client;

import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

public record PlasticOrderStatus(@NotNull String orderId, @NotNull VendorOrderStatus status, OffsetDateTime updatedAt) {
}
