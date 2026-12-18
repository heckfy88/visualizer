package com.demo.cards.production.client;

import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

public record PlasticOrderResponse(@NotNull String orderId, OffsetDateTime acceptedAt) {
}
