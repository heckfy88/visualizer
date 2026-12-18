package com.demo.cards.account.client;

import jakarta.validation.constraints.NotNull;

/** The part of a product model this service reads. */
public record ProductModelDto(@NotNull String code, PaymentSystem paymentSystem, Integer validityYears,
                              String plasticDesignCode) {
}
