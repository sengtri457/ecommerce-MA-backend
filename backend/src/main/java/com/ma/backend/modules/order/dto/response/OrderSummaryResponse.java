package com.ma.backend.modules.order.dto.response;

import com.ma.backend.modules.order.enums.OrderStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderSummaryResponse {
    private UUID orderId;
    private String orderNumber;
    private UUID customerId;
    private OrderStatus status;
    private int itemCount;
    private BigDecimal totalAmount;
    private String currency;
    private String paymentMethod;
    private LocalDate estimatedShipDate;
    private Instant createdAt;
    private Instant updatedAt;
}
