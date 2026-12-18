package com.acme.fixture.kafka;

import com.acme.fixture.model.Events;
import com.demo.integrationmap.IntegrationInfo;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** Topics the scanner can't read, with and without @IntegrationInfo. */
@Component
public class DynamicPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public DynamicPublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void concatenated(String region, Events.AuditEvent event) {
        kafkaTemplate.send("fixture.audit." + region, event);
    }

    public void fromParameter(String topic, Events.AuditEvent event) {
        kafkaTemplate.send(topic, event);
    }

    @IntegrationInfo(topic = "${fixture.topics.declared}", description = "Sends to a declared topic")
    public void declared(String suffix, Events.AuditEvent event) {
        kafkaTemplate.send("fixture.declared." + suffix, event);
    }

    @IntegrationInfo(topic = "fixture.something-else")
    public void mismatched(Events.AuditEvent event) {
        kafkaTemplate.send("fixture.real", event);
    }
}
