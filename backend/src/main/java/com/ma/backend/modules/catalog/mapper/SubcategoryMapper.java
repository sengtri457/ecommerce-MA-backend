package com.ma.backend.modules.catalog.mapper;

import com.ma.backend.modules.catalog.dto.request.SubcategoryRequest;
import com.ma.backend.modules.catalog.dto.response.SubcategoryResponse;
import com.ma.backend.modules.catalog.entity.Subcategory;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface SubcategoryMapper {

    @Mapping(target = "category", ignore = true)
    Subcategory toEntity(SubcategoryRequest request);

    SubcategoryResponse toResponse(Subcategory subcategory);
}