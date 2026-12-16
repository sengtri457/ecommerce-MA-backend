package com.ma.backend.modules.review.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductRatingSummaryResponse {
    private Integer productId;
    private BigDecimal averageRating;
    private long reviewCount;
    private Map<Integer, Long> ratingDistribution;
}
