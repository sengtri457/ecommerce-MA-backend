package com.ma.backend.modules.review.controller;

import com.ma.backend.common.response.PaginationResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.review.dto.request.AdminReviewFilterRequest;
import com.ma.backend.modules.review.dto.response.ReviewResponse;
import com.ma.backend.modules.review.service.ReviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/reviews")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminReviewController {

    private final ReviewService reviewService;

    @GetMapping
    public ResponseEntity<PaginationResponse<List<ReviewResponse>>> getAdminReviews(
            @ModelAttribute AdminReviewFilterRequest filter,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.pagination(
                        "Reviews retrieved successfully",
                        reviewService.getAdminReviews(filter, pageable)
                )
        );
    }

    @DeleteMapping("/{reviewId}")
    public ResponseEntity<Void> deleteReviewAsAdmin(
            @PathVariable UUID reviewId
    ) {
        reviewService.deleteReviewAsAdmin(reviewId);
        return ResponseEntity.noContent().build();
    }
}
