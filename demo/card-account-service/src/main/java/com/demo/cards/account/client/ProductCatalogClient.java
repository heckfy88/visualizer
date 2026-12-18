package com.demo.cards.account.client;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "product-catalog", url = "${clients.product-catalog.url}")
public interface ProductCatalogClient {

    @IntegrationInfo(description = "Reads the payment system and card validity of the product")
    @GetMapping("/api/v1/product-models/{productCode}")
    ProductModelDto getProductModel(@PathVariable("productCode") String productCode);
}
