package com.acme.fixture.model;

import jakarta.validation.constraints.NotBlank;

public record ReturnRequest(@NotBlank String reason) {
}
