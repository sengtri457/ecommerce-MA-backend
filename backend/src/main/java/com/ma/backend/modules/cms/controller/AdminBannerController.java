package com.ma.backend.modules.cms.controller;

import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.cms.dto.request.BannerReorderRequest;
import com.ma.backend.modules.cms.dto.request.BannerRequest;
import com.ma.backend.modules.cms.dto.response.BannerResponse;
import com.ma.backend.modules.cms.service.BannerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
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
@RequestMapping("/api/v1/admin/banners")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminBannerController {

    private final BannerService bannerService;

    @GetMapping
    public ResponseEntity<SuccessResponse<List<BannerResponse>>> listBanners() {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Banners retrieved successfully",
                        bannerService.listAllBanners()
                )
        );
    }

    @GetMapping("/{bannerId}")
    public ResponseEntity<SuccessResponse<BannerResponse>> getBanner(
            @PathVariable UUID bannerId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Banner retrieved successfully",
                        bannerService.getBanner(bannerId)
                )
        );
    }

    @PostMapping
    public ResponseEntity<SuccessResponse<BannerResponse>> createBanner(
            @Valid @RequestBody BannerRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponseUtil.success(
                        HttpStatus.CREATED,
                        "Banner created successfully",
                        bannerService.createBanner(request)
                )
        );
    }

    @PutMapping("/{bannerId}")
    public ResponseEntity<SuccessResponse<BannerResponse>> updateBanner(
            @PathVariable UUID bannerId,
            @Valid @RequestBody BannerRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Banner updated successfully",
                        bannerService.updateBanner(bannerId, request)
                )
        );
    }

    @PatchMapping("/{bannerId}/status")
    public ResponseEntity<Void> updateBannerStatus(
            @PathVariable UUID bannerId,
            @RequestParam boolean isActive
    ) {
        bannerService.updateBannerStatus(bannerId, isActive);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/reorder")
    public ResponseEntity<Void> reorderBanners(
            @Valid @RequestBody BannerReorderRequest request
    ) {
        bannerService.reorderBanners(request);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{bannerId}")
    public ResponseEntity<Void> deleteBanner(
            @PathVariable UUID bannerId
    ) {
        bannerService.deleteBanner(bannerId);
        return ResponseEntity.noContent().build();
    }
}
