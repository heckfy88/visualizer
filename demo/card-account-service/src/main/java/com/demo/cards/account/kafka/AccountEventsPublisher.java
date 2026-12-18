package com.demo.cards.account.kafka;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class AccountEventsPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final String accountOpenedTopic;

    public AccountEventsPublisher(KafkaTemplate<String, Object> kafkaTemplate,
                                  @Value("${app.kafka.topics.account-opened}") String accountOpenedTopic) {
        this.kafkaTemplate = kafkaTemplate;
        this.accountOpenedTopic = accountOpenedTopic;
    }

    @IntegrationInfo(description = "Announces the new account so the card gets embossed")
    public void accountOpened(AccountOpenedEvent event) {
        kafkaTemplate.send(accountOpenedTopic, event.cardId(), event);
    }
}
