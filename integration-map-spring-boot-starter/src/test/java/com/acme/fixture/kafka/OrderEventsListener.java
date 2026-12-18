package com.acme.fixture.kafka;

import com.acme.fixture.model.Events;
import com.acme.fixture.service.Deep;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class OrderEventsListener {

    private final LambdaPublisher lambdaPublisher;
    private final Deep deep;

    public OrderEventsListener(LambdaPublisher lambdaPublisher, Deep deep) {
        this.lambdaPublisher = lambdaPublisher;
        this.deep = deep;
    }

    @KafkaListener(topics = "${fixture.listen.topic}", groupId = "billing")
    public void onPayment(@Header(KafkaHeaders.RECEIVED_KEY) String key, @Payload Events.PaymentDone event) {
        lambdaPublisher.publishAnonymous(event.orderId());
    }

    @KafkaListener(topics = "fixture.shipped", id = "shipping-listener")
    public void onShipped(ConsumerRecord<String, Events.OrderShipped> record, Acknowledgment ack) {
    }

    @KafkaListener(topicPattern = "fixture\\.audit\\..*")
    public void onAudit(String raw) {
    }

    @KafkaListener(topics = "#{'${fixture.spel.topics}'.split(',')}", groupId = "#{'alpha-' + 'group'}")
    public void onAlpha(List<Events.AlphaEvent> events) {
        deep.d01();
    }
}
