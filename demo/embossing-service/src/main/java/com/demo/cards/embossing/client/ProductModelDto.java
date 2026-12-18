package com.demo.cards.embossing.client;

import jakarta.validation.constraints.NotNull;

/** The part of a product model this service reads. */
public record ProductModelDto(@NotNull String code, String plasticDesignCode, PaymentSystem paymentSystem) {
}
