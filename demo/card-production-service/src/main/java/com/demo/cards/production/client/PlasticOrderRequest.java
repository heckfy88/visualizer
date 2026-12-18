package com.demo.cards.production.client;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

@Schema(description = "A plastic order; the embossing file itself goes by SFTP")
public record PlasticOrderRequest(
        @NotBlank String batchId,
        @NotNull @Min(1) Integer cardCount,
        @Schema(example = "PD-101") @NotBlank String plasticDesignCode,
        @NotBlank String branchCode) {
}
