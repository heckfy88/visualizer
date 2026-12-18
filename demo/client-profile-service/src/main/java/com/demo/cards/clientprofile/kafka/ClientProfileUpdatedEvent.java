package com.demo.cards.clientprofile.kafka;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;
import java.util.List;

public record ClientProfileUpdatedEvent(@NotBlank String clientId, List<String> changedFields, @NotNull OffsetDateTime updatedAt) {
}
