package com.demo.cards.embossing.web;

import com.demo.cards.embossing.model.EmbossBatch;
import com.demo.cards.embossing.service.BatchBuilder;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class EmbossBatchController {

    private final BatchBuilder batches;

    public EmbossBatchController(BatchBuilder batches) {
        this.batches = batches;
    }

    @Operation(summary = "Read an embossing batch")
    @GetMapping("/api/v1/emboss-batches/{batchId}")
    public EmbossBatch get(@PathVariable String batchId) {
        return batches.get(batchId);
    }
}
