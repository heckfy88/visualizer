package com.demo.cards.notification.config

import com.demo.cards.notification.kafka.Topics
import org.apache.kafka.clients.admin.NewTopic
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.kafka.config.TopicBuilder
import org.springframework.kafka.support.converter.JsonMessageConverter
import org.springframework.kafka.support.converter.RecordMessageConverter

@Configuration
class KafkaConfig {

    @Bean
    fun notificationSentTopic(): NewTopic = TopicBuilder.name(Topics.NOTIFICATION_SENT).partitions(1).replicas(1).build()

    /** Nobody in the map produces it yet, but the listener needs a topic to subscribe to. */
    @Bean
    fun contactsChangedTopic(@Value("\${app.kafka.topics.contacts-changed}") name: String): NewTopic =
        TopicBuilder.name(name).partitions(1).replicas(1).build()

    @Bean
    fun messageConverter(): RecordMessageConverter = JsonMessageConverter()
}
