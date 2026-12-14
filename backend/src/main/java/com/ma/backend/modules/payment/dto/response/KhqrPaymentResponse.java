package com.ma.backend.modules.payment.dto.response;

import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.payment.enums.PaymentStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KhqrPaymentResponse {
    private UUID paymentId;
    private UUID orderId;
    private String orderNumber;
    private OrderStatus orderStatus;
    private PaymentStatus paymentStatus;
    private String provider;
    private BigDecimal amount;
    private String currency;
    private BigDecimal exchangeRate;
    private String qrPayload;
    private String md5;
    private String deepLink;
    private String providerTransactionId;
    private Instant expiresAt;
    private Instant verifiedAt;
    private String failureReason;
    private Instant createdAt;
}
