package com.demo.cards.application.kafka;

import com.demo.cards.application.api.Channel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.OffsetDateTime;

@Schema(description = "A new card application")
public record ApplicationSubmittedEvent(
        @NotNull String applicationId,
        @Schema(description = "Passport series and number", example = "4510 123456")
        @NotNull @Pattern(regexp = "^\\d{4} \\d{6}$") String passportNumber,
        @NotNull String productCode,
        @NotNull Long requestedLimit,
        @NotNull String currency,
        @NotNull String branchCode,
        @NotNull Channel channel,
        @NotNull OffsetDateTime submittedAt) {
}
