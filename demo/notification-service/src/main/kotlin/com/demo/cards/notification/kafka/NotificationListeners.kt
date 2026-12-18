package com.demo.cards.notification.kafka

import com.demo.cards.notification.service.Notifier
import com.demo.integrationmap.IntegrationInfo
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component

@Component
class NotificationListeners(private val notifier: Notifier) {

    @IntegrationInfo(description = "Tells the client about the decision on their application")
    @KafkaListener(topics = ["\${app.kafka.topics.decision-made}"])
    fun onDecision(event: DecisionNotificationEvent) {
        notifier.notifyClient(event.clientId, "decision-" + event.decision.lowercase())
    }

    @IntegrationInfo(description = "Tells the client their card is on its way")
    @KafkaListener(topics = ["\${app.kafka.topics.production-status:card.production.status-changed}"])
    fun onProductionStatus(event: ProductionStatusNotificationEvent) {
        notifier.notifyClient("batch-" + event.batchId, "production-" + event.status.lowercase())
    }

    @IntegrationInfo(description = "Confirms a card status change to the client")
    @KafkaListener(topics = ["\${app.kafka.topics.card-status}"])
    fun onCardStatus(event: CardStatusNotificationEvent) {
        notifier.notifyClient(event.clientId, "card-" + event.status.lowercase())
    }

    @IntegrationInfo(description = "Confirms new contact details to the client")
    @KafkaListener(topics = ["\${app.kafka.topics.contacts-changed}"])
    fun onContactsChanged(event: ContactsChangedEvent) {
        notifier.notifyClient(event.clientId, "contacts-changed")
    }
}
