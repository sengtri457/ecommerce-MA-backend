package com.ma.backend.modules.catalog.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;

public record ProductImageRequest(

        @NotBlank(message = "Product image URL is required.")
        String imageUrl,

        @PositiveOrZero(message = "Display order must be zero or greater.")
        Integer displayOrder

) {}