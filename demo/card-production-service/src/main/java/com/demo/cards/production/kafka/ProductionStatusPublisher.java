package com.demo.cards.production.kafka;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class ProductionStatusPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${app.kafka.topics.production-status:card.production.status-changed}")
    private String topic;

    public ProductionStatusPublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @IntegrationInfo(description = "Announces production progress")
    public void statusChanged(ProductionStatusChangedEvent event) {
        kafkaTemplate.send(topic, event.batchId(), event);
    }
}
