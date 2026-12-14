package com.ma.backend.modules.payment.dto.response;

import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.payment.enums.PaymentStatus;
import com.ma.backend.modules.payment.enums.RefundStatus;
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
public class RefundResponse {
    private UUID refundId;
    private UUID orderId;
    private String orderNumber;
    private UUID paymentTransactionId;
    private UUID customerId;
    private RefundStatus status;
    private OrderStatus orderStatus;
    private PaymentStatus paymentStatus;
    private BigDecimal amount;
    private String currency;
    private String reason;
    private String customerRefundAccount;
    private UUID reviewedBy;
    private Instant reviewedAt;
    private String reviewNote;
    private String payoutReference;
    private boolean restockInventory;
    private Instant restockedAt;
    private Instant completedAt;
    private Instant createdAt;
    private Instant updatedAt;
}
