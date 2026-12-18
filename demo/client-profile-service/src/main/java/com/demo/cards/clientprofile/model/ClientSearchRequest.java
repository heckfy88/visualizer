package com.demo.cards.clientprofile.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ClientSearchRequest(
        @Schema(description = "Passport series and number", example = "4510 123456")
        @NotBlank @Pattern(regexp = "^\\d{4} \\d{6}$") String passportNumber) {
}
