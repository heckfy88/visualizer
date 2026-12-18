package com.acme.fixture.service;

import com.acme.fixture.client.CatalogClient;
import com.acme.fixture.kafka.OrderPublisher;
import com.acme.fixture.model.CreateOrder;
import com.acme.fixture.model.OrderCreated;
import com.acme.fixture.model.OrderStatus;
import com.acme.shared.PricingClient;
import org.springframework.stereotype.Service;

@Service
public class OrderService {

    private final CatalogClient catalog;
    private final PricingClient pricing;
    private final OrderPublisher publisher;

    public OrderService(CatalogClient catalog, PricingClient pricing, OrderPublisher publisher) {
        this.catalog = catalog;
        this.pricing = pricing;
        this.publisher = publisher;
    }

    public OrderCreated create(CreateOrder order) {
        catalog.item(order.sku());
        pricing.price(order.sku());
        publisher.publishCreated("o-1", order.sku());
        return new OrderCreated("o-1", OrderStatus.NEW);
    }
}
