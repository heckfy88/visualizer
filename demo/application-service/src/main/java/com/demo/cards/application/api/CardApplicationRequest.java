package com.demo.cards.application.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(description = "A client's application for a credit card")
public record CardApplicationRequest(
        @Schema(description = "Passport series and number", example = "4510 123456")
        @NotBlank @Pattern(regexp = "^\\d{4} \\d{6}$")
        String passportNumber,

        @Schema(description = "Card product the client wants", example = "CLASSIC_VISA")
        @NotBlank @Pattern(regexp = "^[A-Z0-9_]{3,20}$")
        String productCode,

        @Schema(description = "Credit limit the client asks for, in currency units", example = "150000")
        @NotNull @Min(0) @Max(3_000_000)
        Long requestedLimit,

        @Schema(description = "ISO 4217 currency code", example = "RUB")
        @NotBlank @Pattern(regexp = "^[A-Z]{3}$")
        String currency,

        @Schema(description = "Branch where the client will pick up the card", example = "0012")
        @NotBlank @Pattern(regexp = "^\\d{4}$")
        String branchCode,

        @Schema(description = "Where the application came from")
        @NotNull
        Channel channel) {
}
