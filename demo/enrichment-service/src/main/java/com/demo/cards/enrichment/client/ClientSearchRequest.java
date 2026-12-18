package com.demo.cards.enrichment.client;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record ClientSearchRequest(@Schema(example = "4510 123456") @NotBlank String passportNumber) {
}
