package com.ma.backend.modules.recommendation.service;

import com.ma.backend.modules.recommendation.dto.request.RecommendationEventRequest;

public interface RecommendationEventService {

    void recordProductView(Integer productId);

    void recordEvent(RecommendationEventRequest request, String clientIp);
}
