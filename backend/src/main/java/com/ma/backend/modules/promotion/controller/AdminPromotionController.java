package com.ma.backend.modules.promotion.controller;

import com.ma.backend.common.response.PaginationResponse;
import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.promotion.dto.request.AdminPromotionFilterRequest;
import com.ma.backend.modules.promotion.dto.request.PromotionRequest;
import com.ma.backend.modules.promotion.dto.response.PromotionResponse;
import com.ma.backend.modules.promotion.service.PromotionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/promotions")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminPromotionController {

    private final PromotionService promotionService;

    @GetMapping
    public ResponseEntity<PaginationResponse<List<PromotionResponse>>> listPromotions(
            @ModelAttribute AdminPromotionFilterRequest filter,
            @PageableDefault(size = 20, sort = "code", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.pagination(
                        "Promotions retrieved successfully",
                        promotionService.listPromotions(filter, pageable)
                )
        );
    }

    @GetMapping("/{promotionId}")
    public ResponseEntity<SuccessResponse<PromotionResponse>> getPromotion(
            @PathVariable UUID promotionId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Promotion retrieved successfully",
                        promotionService.getPromotion(promotionId)
                )
        );
    }

    @PostMapping
    public ResponseEntity<SuccessResponse<PromotionResponse>> createPromotion(
            @Valid @RequestBody PromotionRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponseUtil.success(
                        HttpStatus.CREATED,
                        "Promotion created successfully",
                        promotionService.createPromotion(request)
                )
        );
    }

    @PutMapping("/{promotionId}")
    public ResponseEntity<SuccessResponse<PromotionResponse>> updatePromotion(
            @PathVariable UUID promotionId,
            @Valid @RequestBody PromotionRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Promotion updated successfully",
                        promotionService.updatePromotion(promotionId, request)
                )
        );
    }

    @PatchMapping("/{promotionId}/status")
    public ResponseEntity<Void> updatePromotionStatus(
            @PathVariable UUID promotionId,
            @RequestParam boolean isActive
    ) {
        promotionService.updatePromotionStatus(promotionId, isActive);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{promotionId}")
    public ResponseEntity<Void> deletePromotion(
            @PathVariable UUID promotionId
    ) {
        promotionService.deletePromotion(promotionId);
        return ResponseEntity.noContent().build();
    }
}
