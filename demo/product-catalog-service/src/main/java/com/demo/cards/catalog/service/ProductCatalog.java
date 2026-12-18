package com.demo.cards.catalog.service;

import com.demo.cards.catalog.model.PaymentSystem;
import com.demo.cards.catalog.model.ProductModel;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory product dictionary. */
@Component
public class ProductCatalog {

    private final Map<String, ProductModel> products = new ConcurrentHashMap<>();

    public ProductCatalog() {
        load();
    }

    public Optional<ProductModel> find(String code) {
        return Optional.ofNullable(products.get(code));
    }

    public List<ProductModel> all() {
        return List.copyOf(products.values());
    }

    public void reload() {
        products.clear();
        load();
    }

    private void load() {
        add(new ProductModel("CLASSIC_VISA", "Classic Visa", PaymentSystem.VISA, "RUB", 10_000L, 300_000L, "PD-101", new BigDecimal("990.00"), 3));
        add(new ProductModel("GOLD_MC", "Gold Mastercard", PaymentSystem.MASTERCARD, "RUB", 50_000L, 1_000_000L, "PD-205", new BigDecimal("2990.00"), 4));
        add(new ProductModel("MIR_PREMIUM", "Mir Premium", PaymentSystem.MIR, "RUB", 100_000L, 3_000_000L, "PD-310", new BigDecimal("4990.00"), 5));
    }

    private void add(ProductModel product) {
        products.put(product.getCode(), product);
    }
}
