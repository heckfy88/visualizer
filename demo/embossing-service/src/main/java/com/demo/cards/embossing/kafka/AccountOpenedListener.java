package com.demo.cards.embossing.kafka;

import com.demo.cards.embossing.service.CardQueue;
import com.demo.integrationmap.IntegrationInfo;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

@Component
public class AccountOpenedListener {

    private final CardQueue queue;

    public AccountOpenedListener(CardQueue queue) {
        this.queue = queue;
    }

    @IntegrationInfo(description = "Queues the new card for tonight's embossing batch")
    @KafkaListener(topics = "${app.kafka.topics.account-opened}")
    public void onAccountOpened(@Payload AccountOpenedEvent event, @Header(KafkaHeaders.RECEIVED_KEY) String key) {
        queue.add(event.cardId());
    }
}
