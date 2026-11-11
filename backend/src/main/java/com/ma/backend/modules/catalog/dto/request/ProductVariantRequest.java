package com.ma.backend.modules.catalog.dto.request;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record ProductVariantRequest(

        @NotBlank(message = "SKU is required.")
        @Size(max = 64, message = "SKU must not exceed 64 characters.")
        String sku,

        @NotBlank(message = "Color name is required.")
        @Size(max = 50, message = "Color name must not exceed 50 characters.")
        String colorName,

        @NotBlank(message = "Color hex code is required.")
        @Pattern(
                regexp = "^#[0-9A-Fa-f]{6}$",
                message = "Color hex code must be a valid hexadecimal color (e.g. #000000)."
        )
        String colorHex,

        @NotBlank(message = "Size is required.")
        @Size(max = 20, message = "Size must not exceed 20 characters.")
        String size,

        @NotNull(message = "Stock quantity is required.")
        @PositiveOrZero(message = "Stock quantity must be zero or greater.")
        Integer stockQuantity,

        @DecimalMin(
                value = "0.01",
                message = "Price override must be greater than zero."
        )
        BigDecimal priceOverride

) {}