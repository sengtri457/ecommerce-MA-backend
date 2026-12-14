package com.ma.backend.modules.order.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminCommerceSummaryResponse {
    private long totalOrders;
    private long paymentPendingOrders;
    private long paidOrders;
    private long cancelledOrders;
    private long refundedOrders;
    private BigDecimal grossPaidRevenue;
    private BigDecimal completedRefundAmount;
    private long pendingRefundRequests;
    private long approvedRefundRequests;
    private long lowStockVariantCount;
    private int lowStockThreshold;
    private long totalUsers;
}
