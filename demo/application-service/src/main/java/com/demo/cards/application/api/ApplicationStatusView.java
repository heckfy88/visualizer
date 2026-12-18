package com.demo.cards.application.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

@Schema(description = "What the client sees about their application")
public class ApplicationStatusView {

    @NotNull
    @Schema(description = "Application id")
    private String applicationId;

    @NotNull
    private ApplicationStatus status;

    @Schema(description = "Card product", example = "CLASSIC_VISA")
    private String productCode;

    @Schema(description = "Approved credit limit, when approved", example = "120000")
    private Long approvedLimit;

    private OffsetDateTime updatedAt;

    public String getApplicationId() {
        return applicationId;
    }

    public void setApplicationId(String applicationId) {
        this.applicationId = applicationId;
    }

    public ApplicationStatus getStatus() {
        return status;
    }

    public void setStatus(ApplicationStatus status) {
        this.status = status;
    }

    public String getProductCode() {
        return productCode;
    }

    public void setProductCode(String productCode) {
        this.productCode = productCode;
    }

    public Long getApprovedLimit() {
        return approvedLimit;
    }

    public void setApprovedLimit(Long approvedLimit) {
        this.approvedLimit = approvedLimit;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
