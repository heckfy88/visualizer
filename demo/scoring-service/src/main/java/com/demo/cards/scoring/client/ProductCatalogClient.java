package com.demo.cards.scoring.client;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "product-catalog", url = "${clients.product-catalog.url}")
public interface ProductCatalogClient {

    @IntegrationInfo(description = "Reads the product limits to cap the approved limit")
    @GetMapping("/api/v1/product-models/{productCode}")
    ProductLimitsDto getProductLimits(@PathVariable("productCode") String productCode);
}
