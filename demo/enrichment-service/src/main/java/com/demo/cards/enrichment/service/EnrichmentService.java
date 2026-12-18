package com.demo.cards.enrichment.service;

import com.demo.cards.enrichment.client.ApplicationClient;
import com.demo.cards.enrichment.client.ApplicationDto;
import com.demo.cards.enrichment.client.ClientProfileClient;
import com.demo.cards.enrichment.client.ClientProfileDto;
import com.demo.cards.enrichment.client.ClientSearchRequest;
import com.demo.cards.enrichment.client.CurrencyDto;
import com.demo.cards.enrichment.client.ReferenceDataClient;
import com.demo.cards.enrichment.kafka.Applicant;
import com.demo.cards.enrichment.kafka.ApplicationEnrichedEvent;
import com.demo.cards.enrichment.kafka.EnrichedApplicationPublisher;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;

@Service
public class EnrichmentService {

    private final ApplicationClient applications;
    private final ClientProfileClient clientProfiles;
    private final ReferenceDataClient referenceData;
    private final EnrichedApplicationPublisher publisher;

    public EnrichmentService(ApplicationClient applications, ClientProfileClient clientProfiles,
                             ReferenceDataClient referenceData, EnrichedApplicationPublisher publisher) {
        this.applications = applications;
        this.clientProfiles = clientProfiles;
        this.referenceData = referenceData;
        this.publisher = publisher;
    }

    public void enrich(String applicationId) {
        ApplicationDto application = applications.getApplication(applicationId);
        ClientProfileDto client = clientProfiles.search(new ClientSearchRequest(application.passportNumber()));
        CurrencyDto currency = referenceData.getCurrency(application.currency());
        Applicant applicant = new Applicant(client.clientId(), application.passportNumber(), client.fullName(),
                client.birthDate(), client.segment());
        publisher.publish(new ApplicationEnrichedEvent(application.applicationId(), application.productCode(),
                application.requestedLimit(), application.currency(), currency.minorUnits(), application.branchCode(),
                application.channel(), applicant, OffsetDateTime.now()));
    }
}
