package com.ma.backend.modules.order.service;

import com.ma.backend.modules.order.dto.response.AdminCommerceSummaryResponse;

public interface AdminDashboardService {

    AdminCommerceSummaryResponse getCommerceSummary(int lowStockThreshold);
}
