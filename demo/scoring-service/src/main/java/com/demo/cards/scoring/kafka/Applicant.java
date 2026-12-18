package com.demo.cards.scoring.kafka;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record Applicant(@NotNull String clientId, @NotNull String passportNumber, @NotNull String fullName,
                        @NotNull LocalDate birthDate) {
}
