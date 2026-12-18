package com.acme.fixture.kafka;

import com.acme.fixture.model.Events;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** BEAN_FIELD: constructor parameter with @Value stored in a final field; also a trivial getter. */
@Component
public class CtorPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final String topic;

    public CtorPublisher(KafkaTemplate<String, Object> kafkaTemplate, @Value("${fixture.topics.ctor}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
    }

    public String getTopic() {
        return topic;
    }

    public void publish(Events.PaymentDone payment) {
        kafkaTemplate.send(topic, payment);
    }

    public void publishViaGetter(Events.OrderShipped shipped) {
        kafkaTemplate.send(getTopic(), shipped.orderId(), shipped);
    }
}
