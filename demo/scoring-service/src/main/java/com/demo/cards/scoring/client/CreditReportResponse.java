package com.demo.cards.scoring.client;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Credit history summary")
public record CreditReportResponse(
        @NotNull String reportId,
        @Schema(description = "Bureau score", example = "712") @NotNull @Min(300) @Max(850) Integer score,
        @NotNull RiskClass riskClass,
        @Schema(description = "Open loans") @Min(0) Integer activeLoans) {
}
