package com.ma.backend.modules.recommendation.service;

import com.ma.backend.modules.recommendation.dto.response.RecommendationFeedResponse;

import java.util.List;
import java.util.UUID;

public interface RecommendationService {

    RecommendationFeedResponse getForYou(
            int limit,
            UUID departmentId,
            List<Integer> recentProductIds,
            List<Integer> excludeProductIds
    );

    RecommendationFeedResponse getSimilarProducts(Integer productId, int limit);

    RecommendationFeedResponse getCartCrossSell(int limit, List<Integer> seedProductIds);
}
