package com.ma.backend.modules.catalog.dto.response;

import java.util.UUID;

public record SubcategoryResponse(
        UUID id,
        String slug,
        String name,
        String iconUrl
) {
}