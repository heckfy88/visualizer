package com.acme.fixture.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

@Schema(description = "A new order")
public record CreateOrder(
        @Schema(description = "Stock keeping unit", example = "SKU-1") @NotBlank @Size(max = 20) String sku,
        @NotNull @Min(1) @Max(100) Integer quantity,
        @DecimalMin(value = "0.0", inclusive = false) BigDecimal price,
        @Pattern(regexp = "^[^@]+@[^@]+$") String email,
        @NotNull OrderStatus status,
        @Valid @Size(min = 1, max = 5) List<OrderLine> lines) {

    public record OrderLine(@NotBlank String sku, @Min(1) int quantity) {
    }
}
