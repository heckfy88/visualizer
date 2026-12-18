package com.demo.cards.application.client;

import jakarta.validation.constraints.NotNull;

public record BranchDto(@NotNull String branchCode, String name, String city, String regionCode) {
}
