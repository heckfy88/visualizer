package com.demo.cards.enrichment.client;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** No url here: it is set by spring.cloud.openfeign.client.config.reference-data.url. */
@FeignClient(name = "reference-data")
public interface ReferenceDataClient {

    @IntegrationInfo(description = "Checks the application currency")
    @GetMapping("/api/v1/currencies/{currencyCode}")
    CurrencyDto getCurrency(@PathVariable("currencyCode") String currencyCode);
}
