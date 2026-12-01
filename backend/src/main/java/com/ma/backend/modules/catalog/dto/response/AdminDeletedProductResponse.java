package com.ma.backend.modules.catalog.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AdminDeletedProductResponse(
        Integer id,
        UUID uuidId,
        String title,
        String brand,
        BigDecimal basePrice,
        BigDecimal originalPrice,
        Integer discountPercent,
        String thumbnailUrl,
        String departmentName,
        String categoryName,
        String subcategoryName,
        Boolean isActive,
        Instant deletedAt
) {
}