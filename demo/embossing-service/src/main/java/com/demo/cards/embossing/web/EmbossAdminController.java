package com.demo.cards.embossing.web;

import com.demo.cards.embossing.model.EmbossBatch;
import com.demo.cards.embossing.service.BatchBuilder;
import com.demo.integrationmap.IntegrationInfo;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class EmbossAdminController {

    private final BatchBuilder batches;

    public EmbossAdminController(BatchBuilder batches) {
        this.batches = batches;
    }

    @IntegrationInfo(technical = true, description = "Rebuilds and resends an embossing batch")
    @PostMapping("/internal/admin/emboss-batches/{batchId}/regenerate")
    public EmbossBatch regenerate(@PathVariable String batchId) {
        return batches.regenerate(batchId);
    }
}
