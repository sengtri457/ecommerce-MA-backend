package com.ma.backend.modules.recommendation.service.impl;

import com.ma.backend.common.exception.RateLimitExceededException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.repository.ProductRepository;
import com.ma.backend.modules.recommendation.config.RecommendationProperties;
import com.ma.backend.modules.recommendation.dto.request.RecommendationEventRequest;
import com.ma.backend.modules.recommendation.entity.RecommendationEvent;
import com.ma.backend.modules.recommendation.enums.RecommendationEventType;
import com.ma.backend.modules.recommendation.enums.RecommendationStrategy;
import com.ma.backend.modules.recommendation.enums.RecommendationSurface;
import com.ma.backend.modules.recommendation.repository.RecommendationEventRepository;
import com.ma.backend.modules.recommendation.repository.RecommendationQueryRepository;
import com.ma.backend.modules.recommendation.repository.UserProductViewRepository;
import com.ma.backend.modules.recommendation.service.RecommendationEventRateLimiter;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.security.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RecommendationEventServiceImplTest {

    @Mock
    private CurrentUserService currentUserService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private UserProductViewRepository userProductViewRepository;
    @Mock
    private RecommendationEventRepository recommendationEventRepository;
    @Mock
    private RecommendationQueryRepository recommendationQueryRepository;

    private RecommendationProperties properties;
    private RecommendationEventServiceImpl service;

    @BeforeEach
    void setUp() {
        properties = new RecommendationProperties();
        properties.setMaxViewsPerUser(3);
        properties.setEventRateLimitPerMinute(2);
        RecommendationEventRateLimiter rateLimiter = new RecommendationEventRateLimiter(properties);
        service = new RecommendationEventServiceImpl(
                currentUserService,
                userRepository,
                productRepository,
                userProductViewRepository,
                recommendationEventRepository,
                recommendationQueryRepository,
                rateLimiter,
                properties
        );
    }

    @Test
    void recordProductViewUpsertsAndPrunesOnlyWhenOverLimit() {
        UUID userId = UUID.randomUUID();
        User activeUser = activeUser(userId, true);
        Product activeProduct = activeProduct(101, true);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(activeUser));
        when(productRepository.findProductDetail(101)).thenReturn(Optional.of(activeProduct));
        when(userProductViewRepository.countByIdUserId(userId)).thenReturn(3L);

        service.recordProductView(101);
        verify(recommendationQueryRepository).upsertProductView(userId, 101);
        verify(recommendationQueryRepository, never()).pruneOldViews(userId, 3);

        when(userProductViewRepository.countByIdUserId(userId)).thenReturn(4L);
        service.recordProductView(101);
        verify(recommendationQueryRepository).pruneOldViews(userId, 3);
    }

    @Test
    void recordProductViewRejectsInactiveUserAndMissingOrInactiveProduct() {
        UUID userId = UUID.randomUUID();
        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(activeUser(userId, false)));

        assertThrows(UnauthorizedException.class, () -> service.recordProductView(101));

        when(userRepository.findById(userId)).thenReturn(Optional.of(activeUser(userId, true)));
        when(productRepository.findProductDetail(101)).thenReturn(Optional.of(activeProduct(101, false)));

        assertThrows(ResourceNotFoundException.class, () -> service.recordProductView(101));
    }

    @Test
    void recordEventPersistsGuestAndAuthenticatedEventsAndEnforcesRateLimit() {
        RecommendationEventRequest guestReq = new RecommendationEventRequest(
                RecommendationSurface.HOME_FOR_YOU,
                RecommendationEventType.CLICK,
                101,
                null,
                RecommendationStrategy.HYBRID,
                0,
                "  guest-session-1  "
        );
        when(currentUserService.getOptionalUserId()).thenReturn(Optional.empty());
        when(productRepository.existsById(101)).thenReturn(true);

        service.recordEvent(guestReq, "127.0.0.1");

        ArgumentCaptor<RecommendationEvent> captor = ArgumentCaptor.forClass(RecommendationEvent.class);
        verify(recommendationEventRepository).save(captor.capture());
        assertNull(captor.getValue().getUserId());
        assertEquals("guest-session-1", captor.getValue().getSessionKey());
        assertEquals((short) 0, captor.getValue().getPosition());

        service.recordEvent(guestReq, "127.0.0.1");
        assertThrows(RateLimitExceededException.class, () -> service.recordEvent(guestReq, "127.0.0.1"));

        UUID authUserId = UUID.randomUUID();
        when(currentUserService.getOptionalUserId()).thenReturn(Optional.of(authUserId));
        when(userRepository.existsById(authUserId)).thenReturn(true);
        when(productRepository.existsById(102)).thenReturn(true);

        RecommendationEventRequest authReq = new RecommendationEventRequest(
                RecommendationSurface.PRODUCT_SIMILAR,
                RecommendationEventType.ADD_TO_BAG,
                101,
                102,
                RecommendationStrategy.SIMILAR,
                2,
                "   "
        );
        service.recordEvent(authReq, "127.0.0.1");
        verify(recommendationEventRepository, org.mockito.Mockito.times(3)).save(any(RecommendationEvent.class));
    }

    @Test
    void recordEventThrowsNotFoundForMissingProductOrSourceProduct() {
        when(currentUserService.getOptionalUserId()).thenReturn(Optional.empty());
        when(productRepository.existsById(999)).thenReturn(false);

        RecommendationEventRequest missingProduct = new RecommendationEventRequest(
                RecommendationSurface.HOME_FOR_YOU,
                RecommendationEventType.IMPRESSION,
                999,
                null,
                RecommendationStrategy.TRENDING_FALLBACK,
                0,
                "guest-missing"
        );
        assertThrows(ResourceNotFoundException.class, () -> service.recordEvent(missingProduct, "127.0.0.1"));

        when(productRepository.existsById(101)).thenReturn(true);
        when(productRepository.existsById(888)).thenReturn(false);
        RecommendationEventRequest missingSource = new RecommendationEventRequest(
                RecommendationSurface.PRODUCT_SIMILAR,
                RecommendationEventType.CLICK,
                101,
                888,
                RecommendationStrategy.SIMILAR,
                1,
                "guest-missing-src"
        );
        assertThrows(ResourceNotFoundException.class, () -> service.recordEvent(missingSource, "127.0.0.1"));
    }

    private User activeUser(UUID id, boolean active) {
        User user = new User();
        user.setId(id);
        user.setActive(active);
        return user;
    }

    private Product activeProduct(int id, boolean active) {
        Product product = new Product();
        product.setId(id);
        product.setIsActive(active);
        return product;
    }
}
