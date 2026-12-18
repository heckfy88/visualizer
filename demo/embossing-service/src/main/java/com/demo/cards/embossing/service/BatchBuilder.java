package com.demo.cards.embossing.service;

import com.demo.cards.embossing.client.CardAccountClient;
import com.demo.cards.embossing.client.EmbossDataDto;
import com.demo.cards.embossing.client.ProductCatalogClient;
import com.demo.cards.embossing.client.ProductModelDto;
import com.demo.cards.embossing.kafka.EmbossFilePublisher;
import com.demo.cards.embossing.kafka.EmbossFileReadyEvent;
import com.demo.cards.embossing.model.BatchStatus;
import com.demo.cards.embossing.model.EmbossBatch;
import com.demo.cards.embossing.model.EmbossBatchCard;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class BatchBuilder {

    private final CardAccountClient cardAccount;
    private final ProductCatalogClient productCatalog;
    private final EmbossFilePublisher publisher;
    private final Map<String, EmbossBatch> batches = new ConcurrentHashMap<>();
    private final AtomicInteger sequence = new AtomicInteger();

    public BatchBuilder(CardAccountClient cardAccount, ProductCatalogClient productCatalog, EmbossFilePublisher publisher) {
        this.cardAccount = cardAccount;
        this.productCatalog = productCatalog;
        this.publisher = publisher;
    }

    public EmbossBatch build(List<String> cardIds) {
        List<EmbossBatchCard> cards = new ArrayList<>();
        for (String cardId : cardIds) {
            EmbossDataDto data = cardAccount.getEmbossData(cardId);
            ProductModelDto product = productCatalog.getProductModel(data.productCode());
            cards.add(new EmbossBatchCard(cardId, data.productCode(), product.plasticDesignCode(), data.branchCode()));
        }
        String batchId = "B-" + LocalDate.now() + "-" + sequence.incrementAndGet();
        EmbossBatch batch = new EmbossBatch(batchId, BatchStatus.READY, OffsetDateTime.now(), cards.size(), cards);
        batches.put(batchId, batch);
        send(batch);
        return batch;
    }

    public EmbossBatch regenerate(String batchId) {
        EmbossBatch old = get(batchId);
        List<String> cardIds = old.cards().stream().map(EmbossBatchCard::cardId).toList();
        return build(cardIds);
    }

    public EmbossBatch get(String batchId) {
        EmbossBatch batch = batches.get(batchId);
        if (batch == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No batch " + batchId);
        }
        return batch;
    }

    private void send(EmbossBatch batch) {
        EmbossBatchCard first = batch.cards().get(0);
        publisher.publish(new EmbossFileReadyEvent(batch.batchId(), "emboss_" + batch.batchId() + ".dat",
                batch.cardCount(), first.plasticDesignCode(), first.branchCode(), batch.createdAt()));
    }
}
