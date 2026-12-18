package com.demo.cards.scoring.kafka;

import com.demo.cards.scoring.service.ScoringService;
import com.demo.integrationmap.IntegrationInfo;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class EnrichedApplicationListener {

    private final ScoringService scoring;

    public EnrichedApplicationListener(ScoringService scoring) {
        this.scoring = scoring;
    }

    @IntegrationInfo(description = "Scores the application")
    @KafkaListener(topics = KafkaTopics.APPLICATION_ENRICHED)
    public void onEnriched(ConsumerRecord<String, ApplicationEnrichedEvent> record) {
        scoring.score(record.value());
    }
}
