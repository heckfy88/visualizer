package com.demo.cards.account.kafka;

import com.demo.cards.account.service.AccountService;
import com.demo.integrationmap.IntegrationInfo;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class DecisionListener {

    private final AccountService accounts;

    public DecisionListener(AccountService accounts) {
        this.accounts = accounts;
    }

    @IntegrationInfo(description = "Opens a card account for an approved application")
    @KafkaListener(id = "card-account-decisions", topics = "${app.kafka.topics.decision-made}")
    public void onDecision(DecisionEvent event) {
        accounts.openAccount(event);
    }
}
