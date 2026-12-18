package com.demo.cards.notification.service

import com.demo.cards.notification.client.ClientProfileClient
import com.demo.cards.notification.kafka.NotificationSentEvent
import com.demo.cards.notification.kafka.NotificationSentPublisher
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.OffsetDateTime
import java.util.UUID

@Service
class Notifier(
    private val clientProfile: ClientProfileClient,
    private val publisher: NotificationSentPublisher,
) {
    private val log = LoggerFactory.getLogger(Notifier::class.java)

    fun notifyClient(clientId: String, template: String) {
        val contacts = retry { clientProfile.getContacts(clientId) }
        val channel = contacts.preferredChannel ?: if (contacts.phone != null) "SMS" else "EMAIL"
        log.info("Sending {} to {} by {}", template, clientId, channel)
        publisher.published(
            NotificationSentEvent(
                notificationId = UUID.randomUUID().toString(),
                clientId = clientId,
                channel = channel,
                template = template,
                sentAt = OffsetDateTime.now().toString(),
            )
        )
    }

    /** Not inline on purpose: the lambda is a real Kotlin lambda the scanner has to follow. */
    private fun <T> retry(times: Int = 2, block: () -> T): T {
        var last: RuntimeException? = null
        repeat(times) {
            try {
                return block()
            } catch (e: RuntimeException) {
                last = e
            }
        }
        throw last ?: IllegalStateException("no attempts")
    }
}
