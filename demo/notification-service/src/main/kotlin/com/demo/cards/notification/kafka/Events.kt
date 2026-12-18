package com.demo.cards.notification.kafka

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

/** The part of a scoring decision this service reads. */
data class DecisionNotificationEvent(
    @field:Schema(description = "Application id")
    val applicationId: String,
    @field:Schema(description = "Client to notify")
    val clientId: String,
    @field:Schema(description = "APPROVED, DECLINED or MANUAL_REVIEW")
    val decision: String,
    @field:Schema(description = "Phone for the SMS, if the sender knows it")
    val clientPhone: String? = null,
)

/** The part of a production status change this service reads. */
data class ProductionStatusNotificationEvent(
    @field:Schema(description = "Embossing batch")
    val batchId: String,
    @field:Schema(description = "Production status")
    val status: String,
    val orderId: String? = null,
)

/** The part of a card status change this service reads. */
data class CardStatusNotificationEvent(
    val cardId: String,
    val clientId: String,
    @field:Schema(description = "ACTIVE, BLOCKED or CLOSED")
    val status: String,
)

/** Contacts changed somewhere outside the map. */
data class ContactsChangedEvent(
    val clientId: String,
    val phone: String? = null,
    val email: String? = null,
)

@Schema(description = "A notification was sent to a client")
data class NotificationSentEvent(
    @field:Schema(description = "Notification id")
    @field:NotBlank
    val notificationId: String,
    @field:NotBlank
    val clientId: String,
    @field:Schema(description = "SMS, PUSH or EMAIL")
    val channel: String,
    @field:Schema(description = "Template used", example = "card-approved")
    @field:Size(max = 64)
    val template: String,
    @field:Schema(description = "When it was sent, ISO-8601")
    val sentAt: String,
)
