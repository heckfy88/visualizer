package com.demo.cards.embossing.job;

import com.demo.cards.embossing.service.BatchBuilder;
import com.demo.cards.embossing.service.CardQueue;
import com.demo.integrationmap.IntegrationInfo;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class EmbossBatchJob {

    private final CardQueue queue;
    private final BatchBuilder builder;

    public EmbossBatchJob(CardQueue queue, BatchBuilder builder) {
        this.queue = queue;
        this.builder = builder;
    }

    @IntegrationInfo(description = "Builds tonight's embossing file from the queued cards")
    @Scheduled(cron = "${embossing.batch-cron:0 0 2 * * *}")
    public void buildNightlyBatch() {
        List<String> cardIds = queue.drain();
        if (cardIds.isEmpty()) {
            return;
        }
        builder.build(cardIds);
    }
}
