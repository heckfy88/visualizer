package com.acme.fixture.kafka;

import com.acme.fixture.model.Events;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** BEAN_FIELD: a @Value field; two sends to it in one method are one operation. */
@Component
public class OrderPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${fixture.topics.orders}")
    private String ordersTopic;

    public OrderPublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publishCreated(String orderId, String sku) {
        Events.OrderCreatedEvent event = new Events.OrderCreatedEvent(orderId, sku);
        kafkaTemplate.send(ordersTopic, orderId, event);
        if (sku == null) {
            kafkaTemplate.send(ordersTopic, event);
        }
    }
}
