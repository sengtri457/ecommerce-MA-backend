package com.ma.backend.modules.recommendation.dto.response;

import com.ma.backend.modules.recommendation.enums.RecommendationStrategy;
import com.ma.backend.modules.recommendation.enums.RecommendationSurface;

import java.util.List;

public record RecommendationFeedResponse(
        RecommendationSurface surface,
        RecommendationStrategy strategy,
        List<RecommendedProductResponse> items
) {
}
