package com.demo.cards.catalog.web;

import com.demo.cards.catalog.model.ProductModel;
import com.demo.cards.catalog.service.ProductCatalog;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/v1/product-models")
public class ProductModelController {

    private final ProductCatalog catalog;

    public ProductModelController(ProductCatalog catalog) {
        this.catalog = catalog;
    }

    @Operation(summary = "Read a card product with its limits")
    @GetMapping("/{productCode}")
    public ProductModel get(@PathVariable String productCode) {
        return catalog.find(productCode)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No product " + productCode));
    }

    @GetMapping
    public List<ProductModel> list() {
        return catalog.all();
    }
}
