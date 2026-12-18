package com.demo.cards.account.kafka;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class CardStatusPublisher {

    private static final String TOPIC = String.join(".", "card", "status", "changed");

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public CardStatusPublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @IntegrationInfo(description = "Announces a card status change")
    public void statusChanged(CardStatusChangedEvent event) {
        kafkaTemplate.send(TOPIC, event.cardId(), event);
    }
}
