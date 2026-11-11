package com.ma.backend.modules.catalog.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record SubcategoryRequest(

        @NotNull(message = "Category ID is required.")
        UUID categoryId,

        @NotBlank(message = "Subcategory slug is required.")
        @Size(max = 100, message = "Subcategory slug must not exceed 100 characters.")
        String slug,

        @NotBlank(message = "Subcategory name is required.")
        @Size(max = 100, message = "Subcategory name must not exceed 100 characters.")
        String name,

        String iconUrl

) {}