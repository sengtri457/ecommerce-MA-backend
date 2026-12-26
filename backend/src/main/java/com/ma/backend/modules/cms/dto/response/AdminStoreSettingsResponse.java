package com.ma.backend.modules.cms.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminStoreSettingsResponse {
    private UUID id;
    private String storeName;
    private String supportEmail;
    private String supportPhone;
    private String currency;
    private BigDecimal exchangeRateKhr;
    private String vatNumber;
    private boolean autoAssignCouriers;
    private boolean bakongKhqrEnabled;
    private boolean cashOnDeliveryEnabled;
    private String defaultPaymentMethod;
    private List<PaymentMethodOptionResponse> availablePaymentMethods;
    private Instant updatedAt;
}
