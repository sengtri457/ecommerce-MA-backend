package com.ma.backend.modules.review.service.impl;

import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ForbiddenException;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.repository.ProductRepository;
import com.ma.backend.modules.order.repository.OrderItemRepository;
import com.ma.backend.modules.review.dto.request.CreateReviewRequest;
import com.ma.backend.modules.review.dto.request.UpdateReviewRequest;
import com.ma.backend.modules.review.dto.response.CustomerProductReviewStatusResponse;
import com.ma.backend.modules.review.dto.response.ProductRatingSummaryResponse;
import com.ma.backend.modules.review.dto.response.ReviewResponse;
import com.ma.backend.modules.review.entity.ProductReview;
import com.ma.backend.modules.review.repository.ProductReviewRepository;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.security.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReviewServiceImplTest {

    @Mock
    private ProductReviewRepository productReviewRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private OrderItemRepository orderItemRepository;
    @Mock
    private CurrentUserService currentUserService;

    private ReviewServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ReviewServiceImpl(
                productReviewRepository,
                productRepository,
                userRepository,
                orderItemRepository,
                currentUserService
        );
    }

    @Test
    void createReviewRejectsCustomerWithoutPaidOrDeliveredOrder() {
        UUID userId = UUID.randomUUID();
        User user = activeUser(userId, "Unverified Buyer");
        Product product = activeProduct(101);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(productRepository.findProductDetail(101)).thenReturn(Optional.of(product));
        when(orderItemRepository.existsPurchasedProductByCustomerAndOrderStatuses(
                userId, 101, ReviewServiceImpl.ELIGIBLE_REVIEW_ORDER_STATUSES
        )).thenReturn(false);

        CreateReviewRequest req = new CreateReviewRequest(new BigDecimal("5.0"), "Great", "Love it");

        assertThrows(ForbiddenException.class, () -> service.createReview(101, req));
    }

    @Test
    void createReviewRejectsDuplicateReviewFromSameUser() {
        UUID userId = UUID.randomUUID();
        User user = activeUser(userId, "Repeat Buyer");
        Product product = activeProduct(101);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(productRepository.findProductDetail(101)).thenReturn(Optional.of(product));
        when(orderItemRepository.existsPurchasedProductByCustomerAndOrderStatuses(
                userId, 101, ReviewServiceImpl.ELIGIBLE_REVIEW_ORDER_STATUSES
        )).thenReturn(true);
        when(productReviewRepository.existsByProductIdAndUserId(101, userId)).thenReturn(true);

        CreateReviewRequest req = new CreateReviewRequest(new BigDecimal("4.5"), "Duplicate", "Attempt");

        assertThrows(ConflictException.class, () -> service.createReview(101, req));
    }

    @Test
    void createUpdateAndDeleteSyncProductRatingAndReviewCount() {
        UUID userId = UUID.randomUUID();
        UUID reviewId = UUID.randomUUID();
        User user = activeUser(userId, "Dara Sok");
        Product product = activeProduct(101);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(productRepository.findProductDetail(101)).thenReturn(Optional.of(product));
        when(orderItemRepository.existsPurchasedProductByCustomerAndOrderStatuses(
                userId, 101, ReviewServiceImpl.ELIGIBLE_REVIEW_ORDER_STATUSES
        )).thenReturn(true);
        when(productReviewRepository.existsByProductIdAndUserId(101, userId)).thenReturn(false);
        when(productReviewRepository.saveAndFlush(any(ProductReview.class))).thenAnswer(inv -> {
            ProductReview r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId(reviewId);
            }
            r.setCreatedAt(Instant.now());
            r.setUpdatedAt(Instant.now());
            return r;
        });
        when(productReviewRepository.countByProductId(101)).thenReturn(1L, 1L, 0L);
        when(productReviewRepository.findAverageRatingByProductId(101)).thenReturn(4.5, 5.0);

        ReviewResponse created = service.createReview(
                101,
                new CreateReviewRequest(new BigDecimal("4.5"), "  Crisp wool ", " Fits true to size ")
        );
        assertEquals(reviewId, created.getId());
        assertTrue(created.isVerifiedPurchase());
        assertEquals(new BigDecimal("4.5"), product.getRating());
        assertEquals(1, product.getReviewCount());

        ProductReview persisted = new ProductReview();
        persisted.setId(reviewId);
        persisted.setProduct(product);
        persisted.setUser(user);
        persisted.setRating(new BigDecimal("4.5"));
        when(productReviewRepository.findByIdAndProductId(reviewId, 101)).thenReturn(Optional.of(persisted));

        ReviewResponse updated = service.updateReview(
                101, reviewId, new UpdateReviewRequest(new BigDecimal("5.0"), "Perfect", "Updated")
        );
        assertEquals(new BigDecimal("5.0"), updated.getRating());
        assertEquals(new BigDecimal("5.0"), product.getRating());

        service.deleteReview(101, reviewId);
        verify(productReviewRepository).delete(persisted);
        assertEquals(new BigDecimal("0.0"), product.getRating());
        assertEquals(0, product.getReviewCount());
    }

    @Test
    void updateReviewRejectsNonOwner() {
        UUID ownerId = UUID.randomUUID();
        UUID otherId = UUID.randomUUID();
        UUID reviewId = UUID.randomUUID();
        User owner = activeUser(ownerId, "Owner");
        User other = activeUser(otherId, "Other");
        Product product = activeProduct(101);

        ProductReview persisted = new ProductReview();
        persisted.setId(reviewId);
        persisted.setProduct(product);
        persisted.setUser(owner);
        persisted.setRating(new BigDecimal("4.0"));

        when(currentUserService.getUserId()).thenReturn(otherId);
        when(userRepository.findById(otherId)).thenReturn(Optional.of(other));
        when(productReviewRepository.findByIdAndProductId(reviewId, 101)).thenReturn(Optional.of(persisted));

        assertThrows(
                ForbiddenException.class,
                () -> service.updateReview(101, reviewId, new UpdateReviewRequest(new BigDecimal("2.0"), "Hacked", "No"))
        );
    }

    @Test
    void getProductRatingSummaryBuildsOneToFiveHistogram() {
        Product product = activeProduct(101);
        when(productRepository.findProductDetail(101)).thenReturn(Optional.of(product));
        when(productReviewRepository.countByProductId(101)).thenReturn(3L);
        when(productReviewRepository.findAverageRatingByProductId(101)).thenReturn(4.33);
        when(productReviewRepository.countGroupedByRatingForProduct(101)).thenReturn(List.of(
                new Object[]{new BigDecimal("5.0"), 2L},
                new Object[]{new BigDecimal("3.0"), 1L}
        ));

        ProductRatingSummaryResponse summary = service.getProductRatingSummary(101);

        assertEquals(new BigDecimal("4.3"), summary.getAverageRating());
        assertEquals(3L, summary.getReviewCount());
        assertEquals(2L, summary.getRatingDistribution().get(5));
        assertEquals(0L, summary.getRatingDistribution().get(4));
        assertEquals(1L, summary.getRatingDistribution().get(3));
    }

    @Test
    void getMyProductReviewStatusReflectsEligibilityAndExistingReview() {
        UUID userId = UUID.randomUUID();
        User user = activeUser(userId, "Dara Sok");
        Product product = activeProduct(101);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(productRepository.findProductDetail(101)).thenReturn(Optional.of(product));

        // 1. Not purchased -> not eligible, not reviewed
        when(orderItemRepository.existsPurchasedProductByCustomerAndOrderStatuses(
                userId, 101, ReviewServiceImpl.ELIGIBLE_REVIEW_ORDER_STATUSES
        )).thenReturn(false);
        when(productReviewRepository.findByProductIdAndUserId(101, userId)).thenReturn(Optional.empty());

        CustomerProductReviewStatusResponse nonBuyer = service.getMyProductReviewStatus(101);
        assertFalse(nonBuyer.isEligibleToReview());
        assertFalse(nonBuyer.isHasReviewed());
        assertNull(nonBuyer.getReview());

        // 2. Purchased, not yet reviewed
        when(orderItemRepository.existsPurchasedProductByCustomerAndOrderStatuses(
                userId, 101, ReviewServiceImpl.ELIGIBLE_REVIEW_ORDER_STATUSES
        )).thenReturn(true);
        CustomerProductReviewStatusResponse eligible = service.getMyProductReviewStatus(101);
        assertTrue(eligible.isEligibleToReview());
        assertFalse(eligible.isHasReviewed());
        assertNull(eligible.getReview());

        // 3. Purchased & reviewed
        ProductReview review = new ProductReview();
        review.setId(UUID.randomUUID());
        review.setProduct(product);
        review.setUser(user);
        review.setRating(new BigDecimal("5.0"));
        review.setTitle("Loved it");
        when(productReviewRepository.findByProductIdAndUserId(101, userId)).thenReturn(Optional.of(review));

        CustomerProductReviewStatusResponse reviewed = service.getMyProductReviewStatus(101);
        assertTrue(reviewed.isEligibleToReview());
        assertTrue(reviewed.isHasReviewed());
        assertNotNull(reviewed.getReview());
        assertEquals(new BigDecimal("5.0"), reviewed.getReview().getRating());
    }

    private User activeUser(UUID userId, String fullName) {
        User u = new User();
        u.setId(userId);
        u.setEmail(userId + "@test.com");
        u.setFullName(fullName);
        u.setRole(Role.ROLE_CUSTOMER);
        u.setActive(true);
        return u;
    }

    private Product activeProduct(Integer id) {
        Product p = new Product();
        p.setId(id);
        p.setUuidId(UUID.randomUUID());
        p.setTitle("Cashmere Overcoat");
        p.setBrand("MA Atelier");
        p.setBasePrice(new BigDecimal("180.00"));
        p.setOriginalPrice(new BigDecimal("200.00"));
        p.setIsActive(true);
        return p;
    }
}
