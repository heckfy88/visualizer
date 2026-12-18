package com.acme.fixture.kafka;

import com.acme.fixture.model.Events;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** CONFIG_PROPERTIES: getter chains on @ConfigurationProperties beans (a class and a record). */
@Component
public class ConfigPropsPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final FixtureTopicsProperties topics;
    private final RecordTopicsProperties recordTopics;

    public ConfigPropsPublisher(KafkaTemplate<String, Object> kafkaTemplate, FixtureTopicsProperties topics,
                                RecordTopicsProperties recordTopics) {
        this.kafkaTemplate = kafkaTemplate;
        this.topics = topics;
        this.recordTopics = recordTopics;
    }

    public void shipped(Events.OrderShipped event) {
        kafkaTemplate.send(topics.getTopics().getShipped(), event.orderId(), event);
    }

    public void refunded(Events.PaymentDone event) {
        kafkaTemplate.send(recordTopics.refundTopic(), event);
    }
}
