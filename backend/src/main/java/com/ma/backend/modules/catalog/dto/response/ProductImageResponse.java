package com.ma.backend.modules.catalog.dto.response;

import java.util.UUID;

public record ProductImageResponse(
        UUID id,
        String imageUrl,
        Integer displayOrder
) {}
