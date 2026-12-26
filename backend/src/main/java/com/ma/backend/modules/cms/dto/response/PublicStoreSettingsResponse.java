package com.ma.backend.modules.cms.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicStoreSettingsResponse {
    private String storeName;
    private String supportEmail;
    private String supportPhone;
    private String currency;
    private BigDecimal exchangeRateKhr;
    private BigDecimal standardShippingFee;
    private BigDecimal freeShippingThreshold;
    private Integer estimatedShipBusinessDays;
    private Integer refundWindowDays;
    private String refundPolicySummary;
    private String defaultPaymentMethod;
    private List<PaymentMethodOptionResponse> availablePaymentMethods;
}
