package com.acme.shared;

import org.springframework.cloud.openfeign.FeignClient;

/** No url in the annotation: it comes from spring.cloud.openfeign.client.config.pricing.url. */
@FeignClient(name = "pricing")
public interface PricingClient extends PricingApi {
}
