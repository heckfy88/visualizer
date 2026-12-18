package com.demo.cards.catalog.web;

import com.demo.cards.catalog.service.ProductCatalog;
import com.demo.integrationmap.IntegrationInfo;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CacheAdminController {

    private final ProductCatalog catalog;

    public CacheAdminController(ProductCatalog catalog) {
        this.catalog = catalog;
    }

    @IntegrationInfo(technical = true, description = "Reloads the product cache")
    @PostMapping("/internal/admin/cache/evict")
    public void evict() {
        catalog.reload();
    }
}
