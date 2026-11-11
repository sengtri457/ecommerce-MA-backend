package com.ma.backend.modules.catalog.mapper;

import com.ma.backend.modules.catalog.dto.request.ProductVariantRequest;
import com.ma.backend.modules.catalog.dto.response.ProductVariantResponse;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ProductVariantMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "product", ignore = true)
    ProductVariant toEntity(ProductVariantRequest request);

    ProductVariantResponse toResponse(ProductVariant productVariant);
}