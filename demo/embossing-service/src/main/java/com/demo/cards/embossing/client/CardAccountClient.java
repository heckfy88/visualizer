package com.demo.cards.embossing.client;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "card-account", url = "${clients.card-account.url}")
public interface CardAccountClient {

    @IntegrationInfo(description = "Reads the number, name and expiry to emboss")
    @GetMapping("/api/v1/cards/{cardId}/emboss-data")
    EmbossDataDto getEmbossData(@PathVariable("cardId") String cardId);
}
