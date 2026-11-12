package com.ma.backend.modules.catalog.mapper;

import com.ma.backend.modules.catalog.dto.request.SubcategoryRequest;
import com.ma.backend.modules.catalog.dto.response.SubcategoryResponse;
import com.ma.backend.modules.catalog.entity.Subcategory;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring")
public interface SubcategoryMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "category", ignore = true)
    @Mapping(target = "slug", ignore = true)
    Subcategory toEntity(SubcategoryRequest request);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "category", ignore = true)
    @Mapping(target = "slug", ignore = true)
    void toUpdateEntity(SubcategoryRequest request, @MappingTarget Subcategory entity);

    SubcategoryResponse toResponse(Subcategory subcategory);
}