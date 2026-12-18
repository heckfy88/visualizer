package com.demo.cards.account.audit;

import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

public record AuditEvent(@NotNull String cardId, @NotNull String action, String actor, @NotNull OffsetDateTime at) {
}
