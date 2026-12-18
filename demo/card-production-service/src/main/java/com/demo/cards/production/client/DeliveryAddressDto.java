package com.demo.cards.production.client;

import jakarta.validation.constraints.NotNull;

public record DeliveryAddressDto(@NotNull String branchCode, @NotNull String addressLine, String postalCode) {
}
