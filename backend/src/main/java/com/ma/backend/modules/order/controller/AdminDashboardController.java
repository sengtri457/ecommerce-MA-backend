package com.ma.backend.modules.order.controller;

import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.order.dto.response.AdminCommerceSummaryResponse;
import com.ma.backend.modules.order.service.AdminDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/dashboard")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminDashboardController {

    private final AdminDashboardService adminDashboardService;

    @GetMapping("/summary")
    public ResponseEntity<SuccessResponse<AdminCommerceSummaryResponse>> getCommerceSummary(
            @RequestParam(defaultValue = "5") int lowStockThreshold
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Commerce summary retrieved successfully",
                        adminDashboardService.getCommerceSummary(lowStockThreshold)
                )
        );
    }
}
