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
public class CheckoutOrderResponse {
    private UUID orderId;
    private String orderNumber;
    private OrderStatus status;
    private String paymentMethod;
    private Instant paymentExpiresAt;
    private String currency;
    private BigDecimal exchangeRate;
    private BigDecimal subtotal;
    private BigDecimal shippingFee;
    private BigDecimal discountAmount;
    private BigDecimal totalAmount;
    private String appliedPromoCode;
    private ShippingAddressSnapshotResponse shippingAddress;
    private List<CheckoutItemSnapshotResponse> items;
    private String notes;
    private LocalDate estimatedShipDate;
    private Integer refundWindowDays;
    private Instant createdAt;
}
