package com.demo.cards.production.client;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "reference-data", url = "${clients.reference-data.url}")
public interface ReferenceDataClient {

    @IntegrationInfo(description = "Reads where the vendor delivers the cards")
    @GetMapping("/api/v1/branches/{branchCode}/delivery-address")
    DeliveryAddressDto getDeliveryAddress(@PathVariable("branchCode") String branchCode);
}
