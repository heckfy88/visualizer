package com.demo.cards.catalog.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "A card product: limits, payment system and plastic design")
public class ProductModel {

    @Schema(description = "Product code", example = "CLASSIC_VISA")
    @NotBlank @Pattern(regexp = "^[A-Z0-9_]{3,20}$")
    private String code;

    @Schema(description = "Name shown to clients", example = "Classic Visa")
    @NotBlank @Size(max = 100)
    private String name;

    @NotNull
    private PaymentSystem paymentSystem;

    @Schema(description = "ISO 4217 currency code", example = "RUB")
    @NotBlank @Pattern(regexp = "^[A-Z]{3}$")
    private String currency;

    @Schema(description = "Smallest credit limit", example = "10000")
    @NotNull @Min(0) @Max(3_000_000)
    private Long creditLimitMin;

    @Schema(description = "Largest credit limit", example = "300000")
    @NotNull @Min(0) @Max(3_000_000)
    private Long creditLimitMax;

    @Schema(description = "Plastic design used for embossing", example = "PD-101")
    @NotBlank @Pattern(regexp = "^PD-\\d{3}$")
    private String plasticDesignCode;

    @Schema(description = "Annual fee", example = "990.00")
    @DecimalMin("0.00")
    private BigDecimal annualFee;

    @Schema(description = "Years the card is valid", example = "3")
    @Min(1) @Max(10)
    private Integer validityYears;

    public ProductModel() {
    }

    public ProductModel(String code, String name, PaymentSystem paymentSystem, String currency, Long creditLimitMin,
                        Long creditLimitMax, String plasticDesignCode, BigDecimal annualFee, Integer validityYears) {
        this.code = code;
        this.name = name;
        this.paymentSystem = paymentSystem;
        this.currency = currency;
        this.creditLimitMin = creditLimitMin;
        this.creditLimitMax = creditLimitMax;
        this.plasticDesignCode = plasticDesignCode;
        this.annualFee = annualFee;
        this.validityYears = validityYears;
    }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public PaymentSystem getPaymentSystem() { return paymentSystem; }
    public void setPaymentSystem(PaymentSystem paymentSystem) { this.paymentSystem = paymentSystem; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public Long getCreditLimitMin() { return creditLimitMin; }
    public void setCreditLimitMin(Long creditLimitMin) { this.creditLimitMin = creditLimitMin; }
    public Long getCreditLimitMax() { return creditLimitMax; }
    public void setCreditLimitMax(Long creditLimitMax) { this.creditLimitMax = creditLimitMax; }
    public String getPlasticDesignCode() { return plasticDesignCode; }
    public void setPlasticDesignCode(String plasticDesignCode) { this.plasticDesignCode = plasticDesignCode; }
    public BigDecimal getAnnualFee() { return annualFee; }
    public void setAnnualFee(BigDecimal annualFee) { this.annualFee = annualFee; }
    public Integer getValidityYears() { return validityYears; }
    public void setValidityYears(Integer validityYears) { this.validityYears = validityYears; }
}
