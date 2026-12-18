package com.demo.cards.notification.client

import io.swagger.v3.oas.annotations.media.Schema

/** How to reach a client, as this service reads it. */
data class ClientContactsDto(
    @field:Schema(description = "Client id")
    val clientId: String,
    @field:Schema(description = "Mobile phone", example = "+79161234567")
    val phone: String? = null,
    @field:Schema(description = "E-mail address")
    val email: String? = null,
    @field:Schema(description = "SMS, PUSH or EMAIL")
    val preferredChannel: String? = null,
)
