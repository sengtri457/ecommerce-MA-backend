package com.ma.backend.modules.promotion.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record AppliedPromotionResult(
        UUID promotionId,
        String code,
        BigDecimal discountAmount
) {
}
