package com.demo.cards.application.kafka;

import jakarta.validation.constraints.NotNull;

/** The part of a production status change this service reads. */
public class ProductionStatusEvent {

    @NotNull
    private String batchId;

    @NotNull
    private ProductionStatus status;

    public String getBatchId() {
        return batchId;
    }

    public void setBatchId(String batchId) {
        this.batchId = batchId;
    }

    public ProductionStatus getStatus() {
        return status;
    }

    public void setStatus(ProductionStatus status) {
        this.status = status;
    }
}
