package com.acme.fixture.kafka;

import com.acme.fixture.model.Events;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executor;

/** Sends inside a lambda and inside an anonymous class. */
@Component
public class LambdaPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final Executor executor;

    @Value("${fixture.topics.returns}")
    private String returnsTopic;

    public LambdaPublisher(KafkaTemplate<String, Object> kafkaTemplate, Executor executor) {
        this.kafkaTemplate = kafkaTemplate;
        this.executor = executor;
    }

    public void publishLater(String orderId) {
        executor.execute(() -> kafkaTemplate.send(returnsTopic, orderId, new Events.OrderShipped(orderId, "returned")));
    }

    public void publishAnonymous(String orderId) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                kafkaTemplate.send(returnsTopic, orderId, new Events.AuditEvent(orderId));
                kafkaTemplate.send("fixture.anonymous", orderId, new Events.AuditEvent(orderId));
            }
        });
    }
}
