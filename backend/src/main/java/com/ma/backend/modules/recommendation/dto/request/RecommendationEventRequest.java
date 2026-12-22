package com.ma.backend.modules.recommendation.dto.request;

import com.ma.backend.modules.recommendation.enums.RecommendationEventType;
import com.ma.backend.modules.recommendation.enums.RecommendationStrategy;
import com.ma.backend.modules.recommendation.enums.RecommendationSurface;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record RecommendationEventRequest(
        @NotNull(message = "Surface is required")
        RecommendationSurface surface,

        @NotNull(message = "Event type is required")
        RecommendationEventType eventType,

        @NotNull(message = "Product ID is required")
        @Positive(message = "Product ID must be positive")
        Integer productId,

        @Positive(message = "Source product ID must be positive")
        Integer sourceProductId,

        @NotNull(message = "Strategy is required")
        RecommendationStrategy strategy,

        @Min(value = 0, message = "Position must be non-negative")
        @Max(value = 32767, message = "Position must be at most 32767")
        Integer position,

        @Size(max = 64, message = "Session key must be at most 64 characters")
        String sessionKey
) {
}
