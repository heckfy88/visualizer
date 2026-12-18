package com.demo.cards.account.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record BlockCardRequest(
        @NotNull BlockReason reason,
        @Schema(description = "Free text from the client") @Size(max = 200) String comment) {
}
