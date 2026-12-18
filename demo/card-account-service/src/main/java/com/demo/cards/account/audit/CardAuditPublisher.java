package com.demo.cards.account.audit;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** Audit trail per region. The topic is built at runtime, so the map can't know it. */
@Component
public class CardAuditPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public CardAuditPublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @IntegrationInfo(description = "Writes the card audit trail of the region")
    public void publish(String region, AuditEvent event) {
        kafkaTemplate.send("card.audit." + region, event);
    }
}
