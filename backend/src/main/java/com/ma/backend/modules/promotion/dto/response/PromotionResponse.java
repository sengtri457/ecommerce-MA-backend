package com.ma.backend.modules.promotion.dto.response;

import com.ma.backend.modules.promotion.enums.DiscountType;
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
public class PromotionResponse {
    private UUID id;
    private String code;
    private DiscountType discountType;
    private BigDecimal discountValue;
    private BigDecimal minOrderAmount;
    private BigDecimal maxDiscountAmount;
    private Integer maxUsage;
    private Integer maxUsagePerUser;
    private Integer timesUsed;
    private Instant startsAt;
    private Instant expiresAt;
    private boolean isActive;
}
