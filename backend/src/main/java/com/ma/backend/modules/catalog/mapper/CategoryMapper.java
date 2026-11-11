package com.ma.backend.modules.catalog.mapper;

import com.ma.backend.modules.catalog.dto.request.CategoryRequest;
import com.ma.backend.modules.catalog.dto.response.CategoryResponse;
import com.ma.backend.modules.catalog.entity.Category;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring",
    uses = SubcategoryMapper.class
)
public interface CategoryMapper {

    @Mapping(target = "department", ignore = true)
    Category toEntity(CategoryRequest request);

    @Mapping(target = "subcategories", ignore = true)
    CategoryResponse toResponse(Category category);

    CategoryResponse toResponseWithSubcategories(Category category);
}