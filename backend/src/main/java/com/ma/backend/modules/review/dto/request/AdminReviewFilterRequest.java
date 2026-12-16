package com.ma.backend.modules.review.dto.request;

import lombok.Data;

import java.math.BigDecimal;
import java.util.UUID;

@Data
public class AdminReviewFilterRequest {
    private Integer productId;
    private UUID userId;
    private BigDecimal minRating;
    private BigDecimal maxRating;
}
