package com.demo.cards.enrichment.client;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "application", url = "${clients.application.url}")
public interface ApplicationClient {

    @IntegrationInfo(description = "Reads the full application")
    @GetMapping("/api/v1/card-applications/{applicationId}")
    ApplicationDto getApplication(@PathVariable("applicationId") String applicationId);
}
