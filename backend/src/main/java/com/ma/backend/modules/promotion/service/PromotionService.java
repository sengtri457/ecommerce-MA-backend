package com.ma.backend.modules.promotion.service;

import com.ma.backend.modules.promotion.dto.AppliedPromotionResult;
import com.ma.backend.modules.promotion.dto.request.AdminPromotionFilterRequest;
import com.ma.backend.modules.promotion.dto.request.PromotionRequest;
import com.ma.backend.modules.promotion.dto.request.ValidatePromotionRequest;
import com.ma.backend.modules.promotion.dto.response.PromotionResponse;
import com.ma.backend.modules.promotion.dto.response.PromotionValidationResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.UUID;

public interface PromotionService {

    Page<PromotionResponse> listPromotions(AdminPromotionFilterRequest filter, Pageable pageable);

    PromotionResponse getPromotion(UUID promotionId);

    PromotionResponse createPromotion(PromotionRequest request);

    PromotionResponse updatePromotion(UUID promotionId, PromotionRequest request);

    void updatePromotionStatus(UUID promotionId, boolean isActive);

    void deletePromotion(UUID promotionId);

    PromotionValidationResponse validatePromotionForCurrentUser(ValidatePromotionRequest request);

    AppliedPromotionResult previewPromotionForCheckout(UUID userId, String rawCode, BigDecimal subtotal);

    AppliedPromotionResult redeemPromotionForOrder(UUID userId, UUID orderId, String rawCode, BigDecimal subtotal);

    void releaseUsageForOrder(UUID orderId);

    String resolveCodeById(UUID promotionId);
}
