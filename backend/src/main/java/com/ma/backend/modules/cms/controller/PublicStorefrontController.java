package com.ma.backend.modules.cms.controller;

import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.cms.dto.response.BannerResponse;
import com.ma.backend.modules.cms.dto.response.PublicStoreSettingsResponse;
import com.ma.backend.modules.cms.service.BannerService;
import com.ma.backend.modules.cms.service.StoreSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/storefront")
@RequiredArgsConstructor
public class PublicStorefrontController {

    private final BannerService bannerService;
    private final StoreSettingsService storeSettingsService;

    @GetMapping("/banners")
    public ResponseEntity<SuccessResponse<List<BannerResponse>>> getActiveBanners() {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Storefront banners retrieved successfully",
                        bannerService.getActiveStorefrontBanners()
                )
        );
    }

    @GetMapping("/settings")
    public ResponseEntity<SuccessResponse<PublicStoreSettingsResponse>> getStorefrontSettings() {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Storefront settings retrieved successfully",
                        storeSettingsService.getPublicSettings()
                )
        );
    }
}
