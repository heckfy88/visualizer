package com.demo.cards.enrichment.kafka;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class EnrichedApplicationPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public EnrichedApplicationPublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @IntegrationInfo(description = "Hands the enriched application to scoring")
    public void publish(ApplicationEnrichedEvent event) {
        kafkaTemplate.send(KafkaTopics.APPLICATION_ENRICHED, event.applicationId(), event);
    }
}
