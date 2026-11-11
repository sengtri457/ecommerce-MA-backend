package com.ma.backend.modules.catalog.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.UUID;

public record DepartmentResponse(
        UUID id,
        String slug,
        String name,
        String iconUrl,
        Integer displayOrder,

        @JsonInclude(JsonInclude.Include.NON_NULL)
        List<CategoryResponse> categories
) {}
