package com.demo.cards.scoring.kafka;

import com.demo.cards.scoring.config.ScoringTopicsProperties;
import com.demo.integrationmap.IntegrationInfo;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class DecisionPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final ScoringTopicsProperties topics;

    public DecisionPublisher(KafkaTemplate<String, Object> kafkaTemplate, ScoringTopicsProperties topics) {
        this.kafkaTemplate = kafkaTemplate;
        this.topics = topics;
    }

    @IntegrationInfo(description = "Announces the decision")
    public void publish(DecisionEvent event) {
        kafkaTemplate.send(topics.getDecisionMade(), event.applicationId(), event);
    }
}
