package com.demo.cards.production.kafka;

import com.demo.cards.production.service.ProductionService;
import com.demo.integrationmap.IntegrationInfo;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class EmbossFileReadyListener {

    private final ProductionService production;

    public EmbossFileReadyListener(ProductionService production) {
        this.production = production;
    }

    @IntegrationInfo(description = "Orders plastic for a new embossing file")
    @KafkaListener(topics = "${app.kafka.topics.emboss-file-ready}")
    public void onEmbossFileReady(EmbossFileReadyEvent event) {
        production.startProduction(event);
    }
}
