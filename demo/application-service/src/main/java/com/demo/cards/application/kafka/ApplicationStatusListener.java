package com.demo.cards.application.kafka;

import com.demo.cards.application.service.ApplicationStore;
import com.demo.integrationmap.IntegrationInfo;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class ApplicationStatusListener {

    private final ApplicationStore store;

    public ApplicationStatusListener(ApplicationStore store) {
        this.store = store;
    }

    @IntegrationInfo(description = "Records the scoring decision on the application")
    @KafkaListener(topics = "${app.kafka.topics.decision-made}")
    public void onDecision(DecisionEvent event) {
        store.recordDecision(event.applicationId(), event.decision(), event.approvedLimit());
    }

    @IntegrationInfo(description = "Shows card production progress to the client")
    @KafkaListener(topicPattern = "card\\.production\\..*")
    public void onProductionStatus(ProductionStatusEvent event) {
        store.recordProduction(event.getBatchId(), event.getStatus());
    }
}
