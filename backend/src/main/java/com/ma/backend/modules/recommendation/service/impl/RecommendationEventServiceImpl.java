package com.ma.backend.modules.recommendation.service.impl;

import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.repository.ProductRepository;
import com.ma.backend.modules.recommendation.config.RecommendationProperties;
import com.ma.backend.modules.recommendation.dto.request.RecommendationEventRequest;
import com.ma.backend.modules.recommendation.entity.RecommendationEvent;
import com.ma.backend.modules.recommendation.repository.RecommendationEventRepository;
import com.ma.backend.modules.recommendation.repository.RecommendationQueryRepository;
import com.ma.backend.modules.recommendation.repository.UserProductViewRepository;
import com.ma.backend.modules.recommendation.service.RecommendationEventRateLimiter;
import com.ma.backend.modules.recommendation.service.RecommendationEventService;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.security.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RecommendationEventServiceImpl implements RecommendationEventService {

    private final CurrentUserService currentUserService;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;
    private final UserProductViewRepository userProductViewRepository;
    private final RecommendationEventRepository recommendationEventRepository;
    private final RecommendationQueryRepository recommendationQueryRepository;
    private final RecommendationEventRateLimiter rateLimiter;
    private final RecommendationProperties properties;

    @Override
    @Transactional
    public void recordProductView(Integer productId) {
        UUID userId = currentUserService.getUserId();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        if (!user.isActive()) {
            throw new UnauthorizedException("User account is inactive.");
        }

        Product product = productRepository.findProductDetail(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found."));
        if (!Boolean.TRUE.equals(product.getIsActive())) {
            throw new ResourceNotFoundException("Product not found.");
        }

        recommendationQueryRepository.upsertProductView(userId, productId);

        int maxViews = properties.getMaxViewsPerUser();
        if (maxViews > 0 && userProductViewRepository.countByIdUserId(userId) > maxViews) {
            recommendationQueryRepository.pruneOldViews(userId, maxViews);
        }
    }

    @Override
    @Transactional
    public void recordEvent(RecommendationEventRequest request, String clientIp) {
        Optional<UUID> optionalUserId = currentUserService.getOptionalUserId();
        String sanitizedSessionKey = StringUtils.hasText(request.sessionKey())
                ? request.sessionKey().trim()
                : null;

        String rateLimitKey = resolveRateLimitKey(optionalUserId, sanitizedSessionKey, clientIp);
        rateLimiter.checkAndRecord(rateLimitKey);

        if (!productRepository.existsById(request.productId())) {
            throw new ResourceNotFoundException("Product not found.");
        }
        if (request.sourceProductId() != null && !productRepository.existsById(request.sourceProductId())) {
            throw new ResourceNotFoundException("Source product not found.");
        }

        UUID resolvedUserId = optionalUserId
                .filter(userRepository::existsById)
                .orElse(null);

        RecommendationEvent event = new RecommendationEvent();
        event.setUserId(resolvedUserId);
        event.setSessionKey(sanitizedSessionKey);
        event.setSurface(request.surface());
        event.setEventType(request.eventType());
        event.setProductId(request.productId());
        event.setSourceProductId(request.sourceProductId());
        event.setStrategy(request.strategy());
        event.setPosition(request.position() != null ? request.position().shortValue() : null);

        recommendationEventRepository.save(event);
    }

    private String resolveRateLimitKey(
            Optional<UUID> userId,
            String sessionKey,
            String clientIp
    ) {
        if (userId.isPresent()) {
            return "user:" + userId.get();
        }
        if (sessionKey != null) {
            return "session:" + sessionKey;
        }
        if (StringUtils.hasText(clientIp)) {
            return "ip:" + clientIp.trim();
        }
        return "anonymous";
    }
}
