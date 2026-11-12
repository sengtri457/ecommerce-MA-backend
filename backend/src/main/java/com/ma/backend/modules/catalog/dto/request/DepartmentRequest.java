package com.ma.backend.modules.catalog.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record DepartmentRequest(

        @Size(max = 50, message = "Department slug must not exceed 50 characters.")
        String slug,

        @NotBlank(message = "Department name is required.")
        @Size(max = 100, message = "Department name must not exceed 100 characters.")
        String name,

        String iconUrl,

        @PositiveOrZero(message = "Display order must be zero or greater.")
        Integer displayOrder

) {
}