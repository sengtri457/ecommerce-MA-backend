package com.ma.backend.modules.review.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ForbiddenException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.repository.ProductRepository;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.order.repository.OrderItemRepository;
import com.ma.backend.modules.review.dto.request.AdminReviewFilterRequest;
import com.ma.backend.modules.review.dto.request.CreateReviewRequest;
import com.ma.backend.modules.review.dto.request.UpdateReviewRequest;
import com.ma.backend.modules.review.dto.response.CustomerProductReviewStatusResponse;
import com.ma.backend.modules.review.dto.response.ProductRatingSummaryResponse;
import com.ma.backend.modules.review.dto.response.ReviewResponse;
import com.ma.backend.modules.review.entity.ProductReview;
import com.ma.backend.modules.review.repository.ProductReviewRepository;
import com.ma.backend.modules.review.service.ReviewService;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.security.service.CurrentUserService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ReviewServiceImpl implements ReviewService {

    public static final Set<OrderStatus> ELIGIBLE_REVIEW_ORDER_STATUSES =
            EnumSet.of(OrderStatus.PAID, OrderStatus.DELIVERED);

    private final ProductReviewRepository productReviewRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final OrderItemRepository orderItemRepository;
    private final CurrentUserService currentUserService;

    @Override
    @Transactional(readOnly = true)
    public Page<ReviewResponse> getPublicProductReviews(Integer productId, Pageable pageable) {
        loadActiveProduct(productId);
        Page<ProductReview> page = productReviewRepository.findByProductId(productId, pageable);
        Set<UUID> customerIds = page.getContent().stream()
                .map(r -> r.getUser().getId())
                .collect(java.util.stream.Collectors.toSet());
        Set<UUID> verifiedUserIds = customerIds.isEmpty()
                ? Set.of()
                : orderItemRepository.findPurchasedCustomerIdsForProduct(
                        productId, customerIds, ELIGIBLE_REVIEW_ORDER_STATUSES
                );
        return page.map(review -> toResponse(review, verifiedUserIds.contains(review.getUser().getId())));
    }

    @Override
    @Transactional(readOnly = true)
    public ProductRatingSummaryResponse getProductRatingSummary(Integer productId) {
        loadActiveProduct(productId);
        long count = productReviewRepository.countByProductId(productId);
        Double avg = count == 0 ? null : productReviewRepository.findAverageRatingByProductId(productId);
        BigDecimal averageRating = avg == null
                ? new BigDecimal("0.0")
                : BigDecimal.valueOf(avg).setScale(1, RoundingMode.HALF_UP);

        Map<Integer, Long> distribution = new LinkedHashMap<>();
        for (int star = 5; star >= 1; star--) {
            distribution.put(star, 0L);
        }
        for (Object[] row : productReviewRepository.countGroupedByRatingForProduct(productId)) {
            if (row == null || row.length < 2 || row[0] == null || row[1] == null) {
                continue;
            }
            BigDecimal ratingValue = row[0] instanceof BigDecimal bd
                    ? bd
                    : new BigDecimal(row[0].toString());
            int bucket = Math.min(5, Math.max(1, ratingValue.setScale(0, RoundingMode.HALF_UP).intValue()));
            long rowCount = ((Number) row[1]).longValue();
            distribution.merge(bucket, rowCount, Long::sum);
        }

        return ProductRatingSummaryResponse.builder()
                .productId(productId)
                .averageRating(averageRating)
                .reviewCount(count)
                .ratingDistribution(distribution)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerProductReviewStatusResponse getMyProductReviewStatus(Integer productId) {
        User customer = loadActiveCurrentUser();
        loadActiveProduct(productId);

        boolean eligibleToReview = orderItemRepository.existsPurchasedProductByCustomerAndOrderStatuses(
                customer.getId(),
                productId,
                ELIGIBLE_REVIEW_ORDER_STATUSES
        );
        ReviewResponse existingReview = productReviewRepository.findByProductIdAndUserId(productId, customer.getId())
                .map(review -> toResponse(review, eligibleToReview))
                .orElse(null);

        return CustomerProductReviewStatusResponse.builder()
                .productId(productId)
                .eligibleToReview(eligibleToReview)
                .hasReviewed(existingReview != null)
                .review(existingReview)
                .build();
    }

    @Override
    @Transactional
    public ReviewResponse createReview(Integer productId, CreateReviewRequest request) {
        User customer = loadActiveCurrentUser();
        Product product = loadActiveProduct(productId);

        boolean hasPurchased = orderItemRepository.existsPurchasedProductByCustomerAndOrderStatuses(
                customer.getId(),
                productId,
                ELIGIBLE_REVIEW_ORDER_STATUSES
        );
        if (!hasPurchased) {
            throw new ForbiddenException(
                    "Only customers with a PAID or DELIVERED order for this product can submit a review."
            );
        }

        if (productReviewRepository.existsByProductIdAndUserId(productId, customer.getId())) {
            throw new ConflictException("You have already submitted a review for this product.");
        }

        ProductReview review = new ProductReview();
        review.setProduct(product);
        review.setUser(customer);
        review.setRating(normalizeRating(request.getRating()));
        review.setTitle(trimToNull(request.getTitle()));
        review.setComment(trimToNull(request.getComment()));

        ProductReview saved = productReviewRepository.saveAndFlush(review);
        syncProductRating(product);
        return toResponse(saved, true);
    }

    @Override
    @Transactional
    public ReviewResponse updateReview(Integer productId, UUID reviewId, UpdateReviewRequest request) {
        User customer = loadActiveCurrentUser();
        ProductReview review = productReviewRepository.findByIdAndProductId(reviewId, productId)
                .orElseThrow(() -> new ResourceNotFoundException("Review not found."));

        if (!review.getUser().getId().equals(customer.getId())) {
            throw new ForbiddenException("You can only update your own review.");
        }

        review.setRating(normalizeRating(request.getRating()));
        review.setTitle(trimToNull(request.getTitle()));
        review.setComment(trimToNull(request.getComment()));

        ProductReview saved = productReviewRepository.saveAndFlush(review);
        syncProductRating(review.getProduct());
        boolean verifiedPurchase = orderItemRepository.existsPurchasedProductByCustomerAndOrderStatuses(
                customer.getId(), productId, ELIGIBLE_REVIEW_ORDER_STATUSES
        );
        return toResponse(saved, verifiedPurchase);
    }

    @Override
    @Transactional
    public void deleteReview(Integer productId, UUID reviewId) {
        User customer = loadActiveCurrentUser();
        ProductReview review = productReviewRepository.findByIdAndProductId(reviewId, productId)
                .orElseThrow(() -> new ResourceNotFoundException("Review not found."));

        if (!review.getUser().getId().equals(customer.getId())) {
            throw new ForbiddenException("You can only delete your own review.");
        }

        Product product = review.getProduct();
        productReviewRepository.delete(review);
        productReviewRepository.flush();
        syncProductRating(product);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ReviewResponse> getAdminReviews(AdminReviewFilterRequest filter, Pageable pageable) {
        if (filter != null && filter.getMinRating() != null && filter.getMaxRating() != null
                && filter.getMinRating().compareTo(filter.getMaxRating()) > 0) {
            throw new BadRequestException("minRating must not exceed maxRating.");
        }
        Specification<ProductReview> spec = buildAdminSpecification(filter);
        Page<ProductReview> page = productReviewRepository.findAll(spec, pageable);

        Map<Integer, Set<UUID>> verifiedByProduct = new HashMap<>();
        Map<Integer, List<UUID>> usersByProduct = new HashMap<>();
        for (ProductReview r : page.getContent()) {
            usersByProduct.computeIfAbsent(r.getProduct().getId(), ignored -> new ArrayList<>())
                    .add(r.getUser().getId());
        }
        for (Map.Entry<Integer, List<UUID>> entry : usersByProduct.entrySet()) {
            verifiedByProduct.put(
                    entry.getKey(),
                    orderItemRepository.findPurchasedCustomerIdsForProduct(
                            entry.getKey(), entry.getValue(), ELIGIBLE_REVIEW_ORDER_STATUSES
                    )
            );
        }

        return page.map(review -> toResponse(
                review,
                verifiedByProduct.getOrDefault(review.getProduct().getId(), Set.of())
                        .contains(review.getUser().getId())
        ));
    }

    @Override
    @Transactional
    public void deleteReviewAsAdmin(UUID reviewId) {
        ProductReview review = productReviewRepository.findById(reviewId)
                .orElseThrow(() -> new ResourceNotFoundException("Review not found."));
        Product product = review.getProduct();
        productReviewRepository.delete(review);
        productReviewRepository.flush();
        syncProductRating(product);
    }

    private Specification<ProductReview> buildAdminSpecification(AdminReviewFilterRequest filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter != null) {
                if (filter.getProductId() != null) {
                    predicates.add(cb.equal(root.get("product").get("id"), filter.getProductId()));
                }
                if (filter.getUserId() != null) {
                    predicates.add(cb.equal(root.get("user").get("id"), filter.getUserId()));
                }
                if (filter.getMinRating() != null) {
                    predicates.add(cb.greaterThanOrEqualTo(root.get("rating"), filter.getMinRating()));
                }
                if (filter.getMaxRating() != null) {
                    predicates.add(cb.lessThanOrEqualTo(root.get("rating"), filter.getMaxRating()));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private void syncProductRating(Product product) {
        long count = productReviewRepository.countByProductId(product.getId());
        BigDecimal syncedRating;
        if (count == 0) {
            syncedRating = new BigDecimal("0.0");
        } else {
            Double avg = productReviewRepository.findAverageRatingByProductId(product.getId());
            syncedRating = avg == null
                    ? new BigDecimal("0.0")
                    : BigDecimal.valueOf(avg).setScale(1, RoundingMode.HALF_UP);
        }
        product.setRating(syncedRating);
        product.setReviewCount((int) count);
        productRepository.save(product);
    }

    private User loadActiveCurrentUser() {
        UUID userId = currentUserService.getUserId();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        if (!user.isActive()) {
            throw new UnauthorizedException("User account is inactive.");
        }
        return user;
    }

    private Product loadActiveProduct(Integer productId) {
        Product product = productRepository.findProductDetail(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found."));
        if (!Boolean.TRUE.equals(product.getIsActive()) || product.getDeletedAt() != null) {
            throw new ResourceNotFoundException("Product not found.");
        }
        return product;
    }

    private BigDecimal normalizeRating(BigDecimal rating) {
        if (rating == null) {
            throw new BadRequestException("Rating is required.");
        }
        return rating.setScale(1, RoundingMode.HALF_UP);
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private ReviewResponse toResponse(ProductReview review, boolean verifiedPurchase) {
        User reviewer = review.getUser();
        String reviewerName = StringUtils.hasText(reviewer.getFullName())
                ? reviewer.getFullName().trim()
                : reviewer.getEmail();

        return ReviewResponse.builder()
                .id(review.getId())
                .productId(review.getProduct().getId())
                .productTitle(review.getProduct().getTitle())
                .userId(reviewer.getId())
                .reviewerName(reviewerName)
                .rating(review.getRating())
                .title(review.getTitle())
                .comment(review.getComment())
                .verifiedPurchase(verifiedPurchase)
                .createdAt(review.getCreatedAt())
                .updatedAt(review.getUpdatedAt())
                .build();
    }
}
