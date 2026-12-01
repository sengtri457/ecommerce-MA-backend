package com.ma.backend.modules.catalog.mapper;

import com.ma.backend.modules.catalog.dto.request.CategoryRequest;
import com.ma.backend.modules.catalog.dto.response.CategoryResponse;
import com.ma.backend.modules.catalog.entity.Category;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring",
    uses = SubcategoryMapper.class
)
public interface CategoryMapper {

    @Mapping(target = "slug", ignore = true)
    @Mapping(target = "department", ignore = true)
    @Mapping(target = "displayOrder", ignore = true)
    Category toEntity(CategoryRequest request);

    @Mapping(target = "subcategories", ignore = true)
    CategoryResponse toResponse(Category category);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "slug", ignore = true)
    @Mapping(target = "department", ignore = true)
    @Mapping(target = "displayOrder", ignore = true)
    void toUpdateEntity(CategoryRequest request, @MappingTarget Category category);

    CategoryResponse toResponseWithSubcategories(Category category);
}