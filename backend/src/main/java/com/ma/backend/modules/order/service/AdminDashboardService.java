package com.ma.backend.modules.order.service;

import com.ma.backend.modules.order.dto.response.AdminCommerceSummaryResponse;
import com.ma.backend.modules.order.dto.response.AdminSalesAnalyticsResponse;
import com.ma.backend.modules.order.dto.response.TopProductSalesResponse;

import java.time.LocalDate;
import java.util.List;

public interface AdminDashboardService {

    AdminCommerceSummaryResponse getCommerceSummary(int lowStockThreshold);

    AdminSalesAnalyticsResponse getSalesAnalytics(LocalDate from, LocalDate to, String timezone);

    List<TopProductSalesResponse> getTopProducts(LocalDate from, LocalDate to, String timezone, int limit);
}
