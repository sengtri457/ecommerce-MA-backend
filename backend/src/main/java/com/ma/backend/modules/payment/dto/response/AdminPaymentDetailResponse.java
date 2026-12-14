package com.ma.backend.modules.payment.dto.response;

import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.payment.enums.PaymentStatus;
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
public class AdminPaymentDetailResponse {
    private UUID paymentId;
    private UUID orderId;
    private String orderNumber;
    private OrderStatus orderStatus;
    private PaymentStatus paymentStatus;
    private String provider;
    private BigDecimal amount;
    private String currency;
    private BigDecimal exchangeRate;
    private String merchantAccountId;
    private String billNumber;
    private String md5;
    private String providerTransactionId;
    private Instant expiresAt;
    private Instant verifiedAt;
    private Instant failedAt;
    private String failureReason;
    private String redactedProviderMetadata;
    private Instant createdAt;
    private Instant updatedAt;
    private List<PaymentStatusHistoryResponse> statusHistory;
}
