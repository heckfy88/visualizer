package com.acme.shared;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record PriceDto(@NotNull String sku, @NotNull @DecimalMin(value = "0.0", inclusive = false) BigDecimal amount) {
}
