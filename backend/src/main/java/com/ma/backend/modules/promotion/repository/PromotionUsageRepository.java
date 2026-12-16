package com.ma.backend.modules.promotion.repository;

import com.ma.backend.modules.promotion.entity.PromotionUsage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PromotionUsageRepository extends JpaRepository<PromotionUsage, UUID> {

    long countByPromotionIdAndUserId(UUID promotionId, UUID userId);

    long countByPromotionId(UUID promotionId);

    List<PromotionUsage> findByOrderId(UUID orderId);
}
