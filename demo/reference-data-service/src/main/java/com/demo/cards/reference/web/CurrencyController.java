package com.demo.cards.reference.web;

import com.demo.cards.reference.model.Currency;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
public class CurrencyController {

    private static final Map<String, Currency> CURRENCIES = Map.of(
            "RUB", new Currency("RUB", "643", "Russian ruble", 2),
            "USD", new Currency("USD", "840", "US dollar", 2));

    @Operation(summary = "Read a currency")
    @GetMapping("/api/v1/currencies/{currencyCode}")
    public Currency getCurrency(@PathVariable String currencyCode) {
        Currency currency = CURRENCIES.get(currencyCode);
        if (currency == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No currency " + currencyCode);
        }
        return currency;
    }
}
