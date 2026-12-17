package com.ma.backend.modules.order.dto.response;

import com.ma.backend.modules.order.enums.OrderStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderDetailResponse {
    private UUID orderId;
    private String orderNumber;
    private UUID customerId;
    private UUID courierId;
    private OrderStatus status;
    private String paymentMethod;
    private String currency;
    private BigDecimal exchangeRate;
    private Instant paymentExpiresAt;
    private String paymentTransactionId;
    private BigDecimal subtotal;
    private BigDecimal shippingFee;
    private BigDecimal discountAmount;
    private BigDecimal totalAmount;
    private ShippingAddressSnapshotResponse shippingAddress;
    private List<CheckoutItemSnapshotResponse> items;
    private List<OrderStatusHistoryResponse> statusHistory;
    private String notes;
    private LocalDate estimatedShipDate;
    private Integer refundWindowDays;
    private Instant refundEligibleUntil;
    private Instant dispatchedAt;
    private Instant deliveredAt;
    private Instant createdAt;
    private Instant updatedAt;
}
