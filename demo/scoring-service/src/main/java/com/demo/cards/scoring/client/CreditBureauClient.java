package com.demo.cards.scoring.client;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "credit-bureau", url = "${clients.credit-bureau.url}")
public interface CreditBureauClient {

    @IntegrationInfo(description = "Requests the applicant's credit history from the bureau")
    @PostMapping("/v2/credit-reports")
    CreditReportResponse requestReport(@RequestBody CreditReportRequest request);
}
