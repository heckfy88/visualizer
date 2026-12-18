package com.acme.fixture.model;

import jakarta.validation.constraints.NotNull;

public record OrderCreated(@NotNull String orderId, OrderStatus status) {
}
