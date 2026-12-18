package com.demo.cards.reference.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

@Schema(description = "A bank branch")
public record Branch(
        @Schema(description = "Branch code", example = "0012") @NotBlank @Pattern(regexp = "^\\d{4}$") String branchCode,
        @Schema(description = "Branch name", example = "Tverskaya") @NotBlank String name,
        @Schema(example = "Moscow") @NotBlank String city,
        @Schema(description = "Street address", example = "Tverskaya st. 7") String address,
        @Schema(description = "Region code", example = "77") @Pattern(regexp = "^\\d{2}$") String regionCode,
        @Schema(description = "IANA time zone", example = "Europe/Moscow") String timeZone) {
}
