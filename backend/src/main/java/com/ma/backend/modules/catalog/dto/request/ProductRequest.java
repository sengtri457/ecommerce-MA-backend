package com.ma.backend.modules.catalog.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record ProductRequest(

        @NotNull(message = "Subcategory ID is required.")
        UUID subcategoryId,

        @NotBlank(message = "Product title is required.")
        @Size(max = 255, message = "Product title must not exceed 255 characters.")
        String title,

        @NotBlank(message = "Product brand is required.")
        @Size(max = 100, message = "Product brand must not exceed 100 characters.")
        String brand,

        String description,

        String material,

        String care,

        @NotNull(message = "Original price is required.")
        @DecimalMin(value = "0.01", message = "Original price must be greater than zero.")
        BigDecimal originalPrice,

        @NotNull(message = "Discount percentage is required.")
        @Min(value = 0)
        @Max(value = 100)
        Integer discountPercent,

        Boolean isNew,

        Boolean isFeatured,

        @Valid
        List<ProductImageRequest> images,

        @Valid
        List<ProductVariantRequest> variants

) {}