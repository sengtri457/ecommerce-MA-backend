package com.ma.backend.modules.catalog.mapper;

import com.ma.backend.modules.catalog.dto.request.ProductImageRequest;
import com.ma.backend.modules.catalog.dto.response.ProductImageResponse;
import com.ma.backend.modules.catalog.entity.ProductImage;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ProductImageMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "product", ignore = true)
    @Mapping(target = "displayOrder", ignore = true)
    ProductImage toEntity(ProductImageRequest request);

    ProductImageResponse toResponse(ProductImage productImage);
}