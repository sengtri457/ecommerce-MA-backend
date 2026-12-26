package com.ma.backend.modules.cms.controller;

import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.cms.dto.request.UpdatePaymentMethodsRequest;
import com.ma.backend.modules.cms.dto.request.UpdateStoreSettingsRequest;
import com.ma.backend.modules.cms.dto.response.AdminStoreSettingsResponse;
import com.ma.backend.modules.cms.service.StoreSettingsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/settings")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminStoreSettingsController {

    private final StoreSettingsService storeSettingsService;

    @GetMapping
    public ResponseEntity<SuccessResponse<AdminStoreSettingsResponse>> getAdminSettings() {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Store settings retrieved successfully",
                        storeSettingsService.getAdminSettings()
                )
        );
    }

    @PutMapping
    public ResponseEntity<SuccessResponse<AdminStoreSettingsResponse>> updateSettings(
            @Valid @RequestBody UpdateStoreSettingsRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Store settings updated successfully",
                        storeSettingsService.updateSettings(request)
                )
        );
    }

    @PatchMapping("/payment-methods")
    public ResponseEntity<SuccessResponse<AdminStoreSettingsResponse>> updatePaymentMethods(
            @Valid @RequestBody UpdatePaymentMethodsRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Payment methods updated successfully",
                        storeSettingsService.updatePaymentMethods(request)
                )
        );
    }
}
