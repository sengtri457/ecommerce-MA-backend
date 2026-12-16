package com.ma.backend.modules.review.controller;

import com.ma.backend.common.response.PaginationResponse;
import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.review.dto.response.ProductRatingSummaryResponse;
import com.ma.backend.modules.review.dto.response.ReviewResponse;
import com.ma.backend.modules.review.service.ReviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/catalog/products/{productId}/reviews")
@RequiredArgsConstructor
public class PublicReviewController {

    private final ReviewService reviewService;

    @GetMapping
    public ResponseEntity<PaginationResponse<List<ReviewResponse>>> getProductReviews(
            @PathVariable Integer productId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.pagination(
                        "Product reviews retrieved successfully",
                        reviewService.getPublicProductReviews(productId, pageable)
                )
        );
    }

    @GetMapping("/summary")
    public ResponseEntity<SuccessResponse<ProductRatingSummaryResponse>> getProductRatingSummary(
            @PathVariable Integer productId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Product rating summary retrieved successfully",
                        reviewService.getProductRatingSummary(productId)
                )
        );
    }
}
