package com.ma.backend.modules.promotion.controller;

import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.promotion.dto.request.ValidatePromotionRequest;
import com.ma.backend.modules.promotion.dto.response.PromotionValidationResponse;
import com.ma.backend.modules.promotion.service.PromotionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/promotions")
@RequiredArgsConstructor
public class PromotionController {

    private final PromotionService promotionService;

    @PostMapping("/validate")
    public ResponseEntity<SuccessResponse<PromotionValidationResponse>> validatePromotion(
            @Valid @RequestBody ValidatePromotionRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Promotion evaluated successfully",
                        promotionService.validatePromotionForCurrentUser(request)
                )
        );
    }
}
