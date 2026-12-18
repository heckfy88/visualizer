package com.acme.fixture.service;

import com.acme.fixture.kafka.LambdaPublisher;
import org.springframework.stereotype.Component;

@Component
public class KafkaNotifier implements Notifier {

    private final LambdaPublisher publisher;

    public KafkaNotifier(LambdaPublisher publisher) {
        this.publisher = publisher;
    }

    @Override
    public void notifyReturn(String orderId) {
        publisher.publishLater(orderId);
    }
}
