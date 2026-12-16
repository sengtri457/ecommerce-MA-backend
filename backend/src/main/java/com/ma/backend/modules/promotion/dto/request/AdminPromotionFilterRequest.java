package com.ma.backend.modules.promotion.dto.request;

import com.ma.backend.modules.promotion.enums.DiscountType;
import lombok.Data;

@Data
public class AdminPromotionFilterRequest {
    private String code;
    private Boolean isActive;
    private DiscountType discountType;
}
