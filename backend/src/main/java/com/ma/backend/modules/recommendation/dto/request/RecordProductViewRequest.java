package com.ma.backend.modules.recommendation.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record RecordProductViewRequest(
        @NotNull(message = "Product ID is required")
        @Positive(message = "Product ID must be positive")
        Integer productId
) {
}
