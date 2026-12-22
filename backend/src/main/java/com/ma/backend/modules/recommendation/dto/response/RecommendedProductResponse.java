package com.ma.backend.modules.recommendation.dto.response;

import com.ma.backend.modules.catalog.dto.response.ProductResponse;
import com.ma.backend.modules.recommendation.enums.RecommendationStrategy;

public record RecommendedProductResponse(
        ProductResponse product,
        String reason,
        double score,
        RecommendationStrategy strategy
) {
}
