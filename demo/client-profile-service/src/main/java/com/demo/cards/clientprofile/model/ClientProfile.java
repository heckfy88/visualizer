package com.demo.cards.clientprofile.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;

import java.time.LocalDate;

@Schema(description = "A bank client")
public record ClientProfile(
        @Schema(description = "Client id", example = "C-100245") @NotBlank String clientId,
        @Schema(description = "Full name as in the passport", example = "Ivanov Ivan Ivanovich") @NotBlank String fullName,
        @Schema(description = "Date of birth", example = "1987-04-12") @NotNull @Past LocalDate birthDate,
        @Schema(description = "Passport series and number", example = "4510 123456") @NotBlank @Pattern(regexp = "^\\d{4} \\d{6}$") String passportNumber,
        @Schema(description = "Mobile phone", example = "+79161234567") @Pattern(regexp = "^\\+7\\d{10}$") String phone,
        @Schema(example = "ivan@example.com") @Email String email,
        @NotNull Segment segment) {
}
