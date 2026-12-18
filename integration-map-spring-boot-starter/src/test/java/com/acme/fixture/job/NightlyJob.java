package com.acme.fixture.job;

import com.acme.fixture.client.CatalogClient;
import com.acme.fixture.kafka.ConfigPropsPublisher;
import com.acme.fixture.model.Events;
import com.demo.integrationmap.IntegrationInfo;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class NightlyJob {

    private final CatalogClient catalog;
    private final ConfigPropsPublisher publisher;

    public NightlyJob(CatalogClient catalog, ConfigPropsPublisher publisher) {
        this.catalog = catalog;
        this.publisher = publisher;
    }

    @IntegrationInfo(description = "Ships yesterday's orders")
    @Scheduled(cron = "${fixture.job.cron}")
    public void nightly() {
        catalog.find("all");
        publisher.shipped(new Events.OrderShipped("o-1", "post"));
    }

    @Scheduled(fixedDelayString = "${fixture.poll:PT30S}", initialDelay = 3_600_000)
    public void poll() {
    }

    @Scheduled(fixedRate = 5000)
    public void tick() {
    }
}
