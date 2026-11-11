package com.ma.backend.modules.catalog.dto.response;

import java.util.List;

public record HomePageProductResponse(
        List<ProductResponse> exclusiveProducts,
        List<ProductResponse> bestSellingProducts
) {}
