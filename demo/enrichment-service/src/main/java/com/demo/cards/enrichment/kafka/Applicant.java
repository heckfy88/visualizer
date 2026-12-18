package com.demo.cards.enrichment.kafka;

import com.demo.cards.enrichment.client.Segment;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

@Schema(description = "Who applies, from the client profile")
public record Applicant(
        @NotNull String clientId,
        @Schema(description = "Passport series and number", example = "4510 123456") @NotNull String passportNumber,
        @Schema(description = "Full name as in the passport") @NotNull String fullName,
        @Schema(description = "Date of birth") @NotNull LocalDate birthDate,
        Segment segment) {
}
