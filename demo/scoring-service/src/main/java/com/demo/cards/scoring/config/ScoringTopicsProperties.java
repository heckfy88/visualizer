package com.demo.cards.scoring.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Topics this service publishes to. */
@ConfigurationProperties("scoring.kafka.topics")
public class ScoringTopicsProperties {

    /** Where scoring decisions go. */
    private String decisionMade = "card.decision.made";

    public String getDecisionMade() {
        return decisionMade;
    }

    public void setDecisionMade(String decisionMade) {
        this.decisionMade = decisionMade;
    }
}
