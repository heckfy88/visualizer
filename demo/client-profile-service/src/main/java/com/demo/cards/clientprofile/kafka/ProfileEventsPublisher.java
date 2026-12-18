package com.demo.cards.clientprofile.kafka;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class ProfileEventsPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public ProfileEventsPublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @IntegrationInfo(description = "Tells whoever cares that a client profile changed")
    public void profileUpdated(ClientProfileUpdatedEvent event) {
        kafkaTemplate.send("client.profile.updated", event.clientId(), event);
    }
}
