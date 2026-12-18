package com.acme.fixture.service;

/** Called through the interface; the walk must reach the implementation. */
public interface Notifier {
    void notifyReturn(String orderId);
}
