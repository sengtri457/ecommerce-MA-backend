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
public class TopProductSalesResponse {
    private Integer productId;
    private String title;
    private String brand;
    private long unitsSold;
    private BigDecimal grossRevenue;
    private long orderCount;
}
