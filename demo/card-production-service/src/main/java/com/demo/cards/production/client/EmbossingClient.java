package com.demo.cards.production.client;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "embossing", url = "${clients.embossing.url}")
public interface EmbossingClient {

    @IntegrationInfo(description = "Reads the batch to order plastic for")
    @GetMapping("/api/v1/emboss-batches/{batchId}")
    EmbossBatchDto getBatch(@PathVariable("batchId") String batchId);
}
