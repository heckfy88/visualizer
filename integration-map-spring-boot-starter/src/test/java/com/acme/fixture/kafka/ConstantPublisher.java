package com.acme.fixture.kafka;

import com.acme.fixture.model.Events;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** CONSTANT, STATIC_FIELD and ProducerRecord sends. */
@Component
public class ConstantPublisher {

    public static final String COMPILE_TIME = "fixture.compile-time";
    private static final String STATIC_TOPIC = String.join(".", "fixture", "static");

    private final KafkaOperations<String, Object> operations;
    private final KafkaTemplate<String, Events.FallbackEvent> typedTemplate;

    @Value("${fixture.topics.record}")
    private String recordTopic;

    public ConstantPublisher(KafkaOperations<String, Object> operations,
                             KafkaTemplate<String, Events.FallbackEvent> typedTemplate) {
        this.operations = operations;
        this.typedTemplate = typedTemplate;
    }

    public void publishLiteral() {
        operations.send("fixture.literal", new Events.AuditEvent("literal"));
    }

    public void publishCompileTime() {
        operations.send(COMPILE_TIME, new Events.AuditEvent("constant"));
    }

    public void publishStatic() {
        operations.send(STATIC_TOPIC, new Events.AuditEvent("static"));
    }

    public void publishRecord(Events.StockAdded event) {
        operations.send(new ProducerRecord<>(recordTopic, event.sku(), event));
    }

    public void publishFallback(java.util.function.Supplier<Events.FallbackEvent> supplier, Object anything) {
        typedTemplate.send("fixture.fallback", supplier.get());
        operations.send("fixture.untyped", anything);
    }
}
