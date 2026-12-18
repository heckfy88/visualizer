package com.demo.cards.production.job;

import com.demo.cards.production.service.ProductionService;
import com.demo.integrationmap.IntegrationInfo;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class VendorStatusPoller {

    private final ProductionService production;

    public VendorStatusPoller(ProductionService production) {
        this.production = production;
    }

    @IntegrationInfo(description = "Polls the vendor for the status of open orders")
    @Scheduled(fixedDelayString = "${production.poll-interval:PT5M}")
    public void pollVendorStatuses() {
        production.pollOpenOrders();
    }
}
