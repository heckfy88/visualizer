package com.demo.cards.notification.kafka

import com.demo.integrationmap.IntegrationInfo
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.stereotype.Component

@Component
class NotificationSentPublisher(private val kafkaTemplate: KafkaTemplate<String, Any>) {

    @IntegrationInfo(description = "Records that a client was notified")
    fun published(event: NotificationSentEvent) {
        kafkaTemplate.send(Topics.NOTIFICATION_SENT, event.clientId, event)
    }
}
