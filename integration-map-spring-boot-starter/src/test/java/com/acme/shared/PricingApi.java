package com.acme.shared;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** A shared API interface, as published by the pricing team in a client library. */
public interface PricingApi {

    @GetMapping("/prices/{sku}")
    PriceDto price(@PathVariable("sku") String sku);
}
