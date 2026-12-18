package com.demo.cards.embossing.kafka;

import com.demo.integrationmap.IntegrationInfo;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class EmbossFilePublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${app.kafka.topics.emboss-file-ready}")
    private String topic;

    public EmbossFilePublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @IntegrationInfo(description = "Tells card production that an embossing file is ready")
    public void publish(EmbossFileReadyEvent event) {
        kafkaTemplate.send(new ProducerRecord<>(topic, event.batchId(), event));
    }
}
