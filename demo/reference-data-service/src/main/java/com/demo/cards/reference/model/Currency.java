package com.demo.cards.reference.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

@Schema(description = "An ISO 4217 currency")
public record Currency(
        @Schema(example = "RUB") @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String code,
        @Schema(example = "643") @Pattern(regexp = "^\\d{3}$") String numericCode,
        @Schema(example = "Russian ruble") @NotBlank String name,
        @Schema(description = "Digits after the decimal point", example = "2") @Min(0) @Max(4) Integer minorUnits) {
}
