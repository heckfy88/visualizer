package com.demo.cards.enrichment.client;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** The part of a client profile this service reads. */
public record ClientProfileDto(@NotNull String clientId, String fullName, LocalDate birthDate, Segment segment) {
}
