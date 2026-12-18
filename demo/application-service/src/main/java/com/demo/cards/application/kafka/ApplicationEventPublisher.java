package com.demo.cards.application.kafka;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class ApplicationEventPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${app.kafka.topics.application-submitted}")
    private String applicationSubmittedTopic;

    public ApplicationEventPublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @IntegrationInfo(description = "Announces a new application so it gets enriched and scored")
    public void publishSubmitted(ApplicationSubmittedEvent event) {
        kafkaTemplate.send(applicationSubmittedTopic, event.applicationId(), event);
    }
}
