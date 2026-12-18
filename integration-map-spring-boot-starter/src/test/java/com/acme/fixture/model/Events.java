package com.acme.fixture.model;

/** Kafka payloads of the fixture. */
public final class Events {
    private Events() {
    }

    public record OrderCreatedEvent(String orderId, String sku) {
    }

    public record PaymentDone(String orderId, long amount) {
    }

    public record OrderShipped(String orderId, String carrier) {
    }

    public record AlphaEvent(String id) {
    }

    public record StockAdded(String sku, int quantity) {
    }

    public record StockRemoved(String sku, int quantity) {
    }

    public record FallbackEvent(String id) {
    }

    public record AuditEvent(String what) {
    }
}
