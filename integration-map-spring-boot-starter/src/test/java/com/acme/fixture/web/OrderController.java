package com.acme.fixture.web;

import com.acme.fixture.model.CreateOrder;
import com.acme.fixture.model.OrderCreated;
import com.acme.fixture.model.OrderView;
import com.acme.fixture.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orders;

    public OrderController(OrderService orders) {
        this.orders = orders;
    }

    @Operation(summary = "Create an order")
    @PostMapping
    public ResponseEntity<OrderCreated> create(@Valid @RequestBody CreateOrder order) {
        return ResponseEntity.ok(orders.create(order));
    }

    @GetMapping("/{orderId}")
    public Optional<OrderView> get(@PathVariable String orderId,
                                   @RequestParam(required = false) String expand,
                                   @RequestHeader("X-Trace") String trace) {
        return Optional.empty();
    }

    @GetMapping(path = {"/legacy/a", "/legacy/b"})
    public String legacy() {
        return "ok";
    }
}
