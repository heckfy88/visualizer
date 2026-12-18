package com.demo.cards.clientprofile.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;

public record ClientUpdateRequest(
        @Schema(example = "+79161234567") @Pattern(regexp = "^\\+7\\d{10}$") String phone,
        @Schema(example = "ivan@example.com") @Email String email,
        ContactChannel preferredChannel) {
}
