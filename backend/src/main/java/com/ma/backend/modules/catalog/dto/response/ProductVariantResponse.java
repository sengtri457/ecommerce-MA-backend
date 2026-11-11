package com.ma.backend.modules.catalog.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ProductVariantResponse(
        UUID id,
        String sku,
        String colorName,
        String colorHex,
        String size,
        Integer stockQuantity,
        BigDecimal priceOverride,
        Instant createdAt
) {}
