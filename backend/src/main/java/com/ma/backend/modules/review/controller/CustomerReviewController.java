package com.ma.backend.modules.review.controller;

import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.review.dto.request.CreateReviewRequest;
import com.ma.backend.modules.review.dto.request.UpdateReviewRequest;
import com.ma.backend.modules.review.dto.response.CustomerProductReviewStatusResponse;
import com.ma.backend.modules.review.dto.response.ReviewResponse;
import com.ma.backend.modules.review.service.ReviewService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/products/{productId}/reviews")
@RequiredArgsConstructor
public class CustomerReviewController {

    private final ReviewService reviewService;

    @GetMapping("/me")
    public ResponseEntity<SuccessResponse<CustomerProductReviewStatusResponse>> getMyReviewStatus(
            @PathVariable Integer productId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Product review eligibility retrieved successfully",
                        reviewService.getMyProductReviewStatus(productId)
                )
        );
    }

    @PostMapping
    public ResponseEntity<SuccessResponse<ReviewResponse>> createReview(
            @PathVariable Integer productId,
            @Valid @RequestBody CreateReviewRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponseUtil.success(
                        HttpStatus.CREATED,
                        "Product review submitted successfully",
                        reviewService.createReview(productId, request)
                )
        );
    }

    @PutMapping("/{reviewId}")
    public ResponseEntity<SuccessResponse<ReviewResponse>> updateReview(
            @PathVariable Integer productId,
            @PathVariable UUID reviewId,
            @Valid @RequestBody UpdateReviewRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Product review updated successfully",
                        reviewService.updateReview(productId, reviewId, request)
                )
        );
    }

    @DeleteMapping("/{reviewId}")
    public ResponseEntity<Void> deleteReview(
            @PathVariable Integer productId,
            @PathVariable UUID reviewId
    ) {
        reviewService.deleteReview(productId, reviewId);
        return ResponseEntity.noContent().build();
    }
}
