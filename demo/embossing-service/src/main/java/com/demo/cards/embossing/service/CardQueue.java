package com.demo.cards.embossing.service;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Cards waiting for the next batch (a database table in real life). */
@Component
public class CardQueue {

    private final ConcurrentLinkedQueue<String> cardIds = new ConcurrentLinkedQueue<>();

    public void add(String cardId) {
        cardIds.add(cardId);
    }

    public List<String> drain() {
        List<String> drained = new ArrayList<>();
        for (String id = cardIds.poll(); id != null; id = cardIds.poll()) {
            drained.add(id);
        }
        return drained;
    }
}
