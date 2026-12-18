package com.demo.cards.embossing.kafka;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

@Schema(description = "An embossing file is ready; the file itself goes to the vendor by SFTP")
public record EmbossFileReadyEvent(
        @NotNull String batchId,
        @Schema(example = "emboss_B-20261218-01.dat") @NotNull String fileName,
        @NotNull @Min(1) Integer cardCount,
        @NotNull String plasticDesignCode,
        @NotNull String branchCode,
        @NotNull OffsetDateTime createdAt) {
}
