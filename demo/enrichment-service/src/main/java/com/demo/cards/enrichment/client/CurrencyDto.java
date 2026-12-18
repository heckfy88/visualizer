package com.demo.cards.enrichment.client;

import jakarta.validation.constraints.NotNull;

public record CurrencyDto(@NotNull String code, String name, Integer minorUnits) {
}
