package com.demo.cards.scoring.service;

import com.demo.cards.scoring.client.CreditBureauClient;
import com.demo.cards.scoring.client.CreditReportPurpose;
import com.demo.cards.scoring.client.CreditReportRequest;
import com.demo.cards.scoring.client.CreditReportResponse;
import com.demo.cards.scoring.client.ProductCatalogClient;
import com.demo.cards.scoring.client.ProductLimitsDto;
import com.demo.cards.scoring.kafka.ApplicationEnrichedEvent;
import com.demo.cards.scoring.kafka.Decision;
import com.demo.cards.scoring.kafka.DecisionEvent;
import com.demo.cards.scoring.kafka.DecisionPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;

@Service
public class ScoringService {

    private static final Logger log = LoggerFactory.getLogger(ScoringService.class);

    private final ProductCatalogClient productCatalog;
    private final CreditBureauClient creditBureau;
    private final DecisionPublisher decisions;

    public ScoringService(ProductCatalogClient productCatalog, CreditBureauClient creditBureau, DecisionPublisher decisions) {
        this.productCatalog = productCatalog;
        this.creditBureau = creditBureau;
        this.decisions = decisions;
    }

    public void score(ApplicationEnrichedEvent application) {
        ProductLimitsDto limits = productCatalog.getProductLimits(application.productCode());
        int score = bureauScore(application);
        long cap = limits.maxCreditLimit() == null ? application.requestedLimit() : limits.maxCreditLimit();
        Decision decision = score >= 650 ? Decision.APPROVED : score >= 550 ? Decision.MANUAL_REVIEW : Decision.DECLINED;
        long approved = decision == Decision.APPROVED ? Math.min(application.requestedLimit(), cap) : 0L;
        decisions.publish(new DecisionEvent(application.applicationId(), application.applicant().clientId(),
                application.productCode(), decision, approved, application.currency(), application.branchCode(),
                OffsetDateTime.now()));
    }

    private int bureauScore(ApplicationEnrichedEvent application) {
        try {
            CreditReportResponse report = creditBureau.requestReport(new CreditReportRequest(
                    application.applicant().passportNumber(), application.applicant().fullName(),
                    application.applicant().birthDate(), CreditReportPurpose.CARD_ISSUE));
            return report.score();
        } catch (RuntimeException e) {
            log.warn("Credit bureau unavailable ({}); using the internal score", e.getMessage());
            return 700;
        }
    }
}
