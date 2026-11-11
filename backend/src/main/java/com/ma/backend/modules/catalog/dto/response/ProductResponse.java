package com.ma.backend.modules.catalog.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ProductResponse(
        Integer id,
        UUID uuidId,
        UUID subcategoryId,
        String title,
        String brand,
        String description,
        String material,
        String care,
        BigDecimal basePrice,
        BigDecimal originalPrice,
        Integer discountPercent,
        BigDecimal rating,
        Integer reviewCount,
        Boolean isNew,
        Boolean isFeatured,
        Instant createdAt,
        Instant updatedAt,
        List<ProductImageResponse> images,

        @JsonInclude(value = JsonInclude.Include.NON_NULL)
        List<ProductVariantResponse> variants,

        @JsonInclude(value = JsonInclude.Include.NON_NULL)
        SubcategoryResponse subcategory
) {}
