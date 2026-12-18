package com.demo.cards.application.service;

import com.demo.cards.application.api.ApplicationStatus;
import com.demo.cards.application.api.CardApplicationRequest;
import com.demo.cards.application.kafka.Decision;
import com.demo.cards.application.kafka.ProductionStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory applications. */
@Component
public class ApplicationStore {

    private static final Logger log = LoggerFactory.getLogger(ApplicationStore.class);

    public record StoredApplication(String id, CardApplicationRequest request, ApplicationStatus status,
                                    Long approvedLimit, OffsetDateTime submittedAt, OffsetDateTime updatedAt) {
        StoredApplication with(ApplicationStatus newStatus, Long limit) {
            return new StoredApplication(id, request, newStatus, limit, submittedAt, OffsetDateTime.now());
        }
    }

    private final Map<String, StoredApplication> applications = new ConcurrentHashMap<>();

    public StoredApplication create(CardApplicationRequest request) {
        OffsetDateTime now = OffsetDateTime.now();
        StoredApplication app = new StoredApplication(UUID.randomUUID().toString(), request,
                ApplicationStatus.SUBMITTED, null, now, now);
        applications.put(app.id(), app);
        return app;
    }

    public Optional<StoredApplication> find(String id) {
        return Optional.ofNullable(applications.get(id));
    }

    public void recordDecision(String applicationId, Decision decision, Long approvedLimit) {
        applications.computeIfPresent(applicationId, (id, app) -> app.with(switch (decision) {
            case APPROVED -> ApplicationStatus.APPROVED;
            case DECLINED -> ApplicationStatus.DECLINED;
            case MANUAL_REVIEW -> ApplicationStatus.MANUAL_REVIEW;
        }, approvedLimit));
    }

    public void recordProduction(String batchId, ProductionStatus status) {
        log.info("Batch {} is now {}", batchId, status);
    }
}
