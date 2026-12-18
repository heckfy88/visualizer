package com.demo.cards.scoring.client;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.LocalDate;

@Schema(description = "Request for a credit history report")
public record CreditReportRequest(
        @Schema(description = "Passport series and number", example = "4510 123456")
        @NotBlank @Pattern(regexp = "^\\d{4} \\d{6}$") String passportNumber,
        @Schema(description = "Full name as in the passport") @NotBlank String fullName,
        @Schema(description = "Date of birth") @NotNull LocalDate birthDate,
        @NotNull CreditReportPurpose purpose) {
}
