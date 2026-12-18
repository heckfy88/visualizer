package com.demo.cards.application.client;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "reference-data", url = "${clients.reference-data.url}", path = "/api/v1")
public interface ReferenceDataClient {

    @IntegrationInfo(description = "Checks the pickup branch")
    @GetMapping("/branches/{branchCode}")
    BranchDto getBranch(@PathVariable("branchCode") String branchCode);
}
