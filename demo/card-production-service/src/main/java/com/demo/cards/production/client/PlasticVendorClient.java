package com.demo.cards.production.client;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "plastic-vendor", url = "${clients.plastic-vendor.url}")
public interface PlasticVendorClient {

    @IntegrationInfo(description = "Orders plastic for an embossing batch")
    @PostMapping("/api/orders")
    PlasticOrderResponse placeOrder(@RequestBody PlasticOrderRequest request);

    @IntegrationInfo(description = "Checks how far the vendor got with an order")
    @GetMapping("/api/orders/{orderId}/status")
    PlasticOrderStatus getOrderStatus(@PathVariable("orderId") String orderId);
}
