package com.ma.backend.modules.review.dto.response;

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
public class ReviewResponse {
    private UUID id;
    private Integer productId;
    private String productTitle;
    private UUID userId;
    private String reviewerName;
    private BigDecimal rating;
    private String title;
    private String comment;
    private boolean verifiedPurchase;
    private Instant createdAt;
    private Instant updatedAt;
}
