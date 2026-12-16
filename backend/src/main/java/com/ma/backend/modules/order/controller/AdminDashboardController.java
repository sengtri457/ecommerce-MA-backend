package com.ma.backend.modules.order.controller;

import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.order.dto.response.AdminCommerceSummaryResponse;
import com.ma.backend.modules.order.dto.response.AdminSalesAnalyticsResponse;
import com.ma.backend.modules.order.dto.response.TopProductSalesResponse;
import com.ma.backend.modules.order.service.AdminDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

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

    @GetMapping("/analytics")
    public ResponseEntity<SuccessResponse<AdminSalesAnalyticsResponse>> getSalesAnalytics(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "Asia/Phnom_Penh") String timezone
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Sales analytics retrieved successfully",
                        adminDashboardService.getSalesAnalytics(from, to, timezone)
                )
        );
    }

    @GetMapping("/top-products")
    public ResponseEntity<SuccessResponse<List<TopProductSalesResponse>>> getTopProducts(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "Asia/Phnom_Penh") String timezone,
            @RequestParam(defaultValue = "10") int limit
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Top-selling products retrieved successfully",
                        adminDashboardService.getTopProducts(from, to, timezone, limit)
                )
        );
    }
}
