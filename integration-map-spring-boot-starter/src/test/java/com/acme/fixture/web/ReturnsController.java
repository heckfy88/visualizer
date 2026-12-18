package com.acme.fixture.web;

import com.acme.fixture.model.ReturnRequest;
import com.acme.fixture.service.Notifier;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReturnsController implements ReturnsApi {

    private final Notifier notifier;

    public ReturnsController(Notifier notifier) {
        this.notifier = notifier;
    }

    @Override
    public String register(String orderId, ReturnRequest request) {
        notifier.notifyReturn(orderId);
        return orderId;
    }
}
