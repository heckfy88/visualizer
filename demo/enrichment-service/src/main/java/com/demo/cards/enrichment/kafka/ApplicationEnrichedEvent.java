package com.demo.cards.enrichment.kafka;

import com.demo.cards.enrichment.client.Channel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

@Schema(description = "An application with everything scoring needs")
public record ApplicationEnrichedEvent(
        @NotNull String applicationId,
        @NotNull String productCode,
        @NotNull @Min(0) @Max(3_000_000) Long requestedLimit,
        @NotNull String currency,
        @Schema(description = "Digits after the decimal point of the currency") Integer currencyMinorUnits,
        @NotNull String branchCode,
        Channel channel,
        @NotNull @Valid Applicant applicant,
        @NotNull OffsetDateTime enrichedAt) {
}
