package com.acme.fixture.kafka;

import com.acme.fixture.model.Events;
import org.springframework.kafka.annotation.KafkaHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Class-level @KafkaListener with @KafkaHandler methods. */
@Component
@KafkaListener(topics = "fixture.inventory", groupId = "inventory")
public class InventoryHandlers {

    @KafkaHandler
    public void onAdded(Events.StockAdded added) {
    }

    @KafkaHandler
    public void onRemoved(Events.StockRemoved removed) {
    }
}
