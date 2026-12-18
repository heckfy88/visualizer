package com.demo.cards.enrichment.kafka;

import com.demo.cards.enrichment.service.EnrichmentService;
import com.demo.integrationmap.IntegrationInfo;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class ApplicationSubmittedListener {

    private final EnrichmentService enrichment;

    public ApplicationSubmittedListener(EnrichmentService enrichment) {
        this.enrichment = enrichment;
    }

    @IntegrationInfo(description = "Enriches a new application with client and reference data")
    @KafkaListener(topics = "${app.kafka.topics.application-submitted}", groupId = "enrichment")
    public void onSubmitted(ApplicationSubmittedEvent event) {
        enrichment.enrich(event.applicationId());
    }
}
