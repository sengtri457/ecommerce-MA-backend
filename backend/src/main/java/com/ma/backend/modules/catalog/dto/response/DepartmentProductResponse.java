package com.ma.backend.modules.catalog.dto.response;

import java.util.List;

public record DepartmentProductResponse(
        List<ProductResponse> newProducts,
        List<ProductResponse> trendingProducts
) {}
