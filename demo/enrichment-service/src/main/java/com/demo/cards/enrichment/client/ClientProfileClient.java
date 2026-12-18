package com.demo.cards.enrichment.client;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "client-profile", url = "${clients.client-profile.url}")
public interface ClientProfileClient {

    @IntegrationInfo(description = "Finds the applicant's client profile by passport")
    @PostMapping("/api/v1/clients/search")
    ClientProfileDto search(@RequestBody ClientSearchRequest request);
}
