package com.ma.backend.modules.catalog.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CategoryRequest(

        @NotNull(message = "Department ID is required.")
        UUID departmentId,

        @Size(max = 100, message = "Category slug must not exceed 100 characters.")
        String slug,

        @NotBlank(message = "Category name is required.")
        @Size(max = 100, message = "Category name must not exceed 100 characters.")
        String name,

        String imageUrl,

        String iconUrl,

        @PositiveOrZero(message = "Display order must be zero or greater.")
        Integer displayOrder

) {}