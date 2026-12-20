package com.demo.integrationmap.starter;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Holds the descriptor once the background scan has built it. Until then {@link #get()} is null and
 * the endpoint answers 503.
 */
public class DescriptorHolder {

    private final AtomicReference<JsonNode> descriptor = new AtomicReference<>();
    private final AtomicReference<String> json = new AtomicReference<>();
    private final CountDownLatch ready = new CountDownLatch(1);

    public JsonNode get() {
        return descriptor.get();
    }

    /** The descriptor rendered as JSON once, or null while the scan runs. */
    public String json() {
        return json.get();
    }

    void set(JsonNode node) {
        json.set(node.toString()); // Jackson 2 renders a tree as JSON
        descriptor.set(node);
        ready.countDown();
    }

    /** Waits for the scan to finish. Meant for tests. */
    public JsonNode await(Duration timeout) throws InterruptedException {
        if (!ready.await(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
            throw new IllegalStateException("Дескриптор карты интеграций не готов за " + timeout);
        }
        return descriptor.get();
    }
}
