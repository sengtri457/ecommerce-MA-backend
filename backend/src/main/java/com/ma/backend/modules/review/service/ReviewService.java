package com.ma.backend.modules.review.service;

import com.ma.backend.modules.review.dto.request.AdminReviewFilterRequest;
import com.ma.backend.modules.review.dto.request.CreateReviewRequest;
import com.ma.backend.modules.review.dto.request.UpdateReviewRequest;
import com.ma.backend.modules.review.dto.response.CustomerProductReviewStatusResponse;
import com.ma.backend.modules.review.dto.response.ProductRatingSummaryResponse;
import com.ma.backend.modules.review.dto.response.ReviewResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface ReviewService {

    Page<ReviewResponse> getPublicProductReviews(Integer productId, Pageable pageable);

    ProductRatingSummaryResponse getProductRatingSummary(Integer productId);

    CustomerProductReviewStatusResponse getMyProductReviewStatus(Integer productId);

    ReviewResponse createReview(Integer productId, CreateReviewRequest request);

    ReviewResponse updateReview(Integer productId, UUID reviewId, UpdateReviewRequest request);

    void deleteReview(Integer productId, UUID reviewId);

    Page<ReviewResponse> getAdminReviews(AdminReviewFilterRequest filter, Pageable pageable);

    void deleteReviewAsAdmin(UUID reviewId);
}
