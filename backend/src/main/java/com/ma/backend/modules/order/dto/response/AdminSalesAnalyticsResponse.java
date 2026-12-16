package com.ma.backend.modules.order.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminSalesAnalyticsResponse {
    private LocalDate from;
    private LocalDate to;
    private String timezone;
    private BigDecimal grossSales;
    private BigDecimal completedRefundAmount;
    private BigDecimal netSales;
    private long totalOrders;
    private long paidOrders;
    private long cancelledOrders;
    private long refundedOrders;
    private BigDecimal averageOrderValue;
    private Map<String, Long> orderStatusCounts;
    private List<DailySalesPointResponse> dailySales;
}
