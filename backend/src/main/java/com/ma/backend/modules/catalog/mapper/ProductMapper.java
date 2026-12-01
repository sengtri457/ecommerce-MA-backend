package com.ma.backend.modules.catalog.mapper;

import com.ma.backend.modules.catalog.dto.request.ProductRequest;
import com.ma.backend.modules.catalog.dto.response.AdminDeletedProductResponse;
import com.ma.backend.modules.catalog.dto.response.ProductResponse;
import com.ma.backend.modules.catalog.entity.Product;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;


@Mapper(
        componentModel = "spring",
        uses = {
                ProductImageMapper.class,
                ProductVariantMapper.class,
                SubcategoryMapper.class
        }
)
public interface ProductMapper {

    // Request -> Entity
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "uuidId", ignore = true)
    @Mapping(target = "subcategory", ignore = true)
    @Mapping(target = "basePrice", ignore = true)
    @Mapping(target = "rating", ignore = true)
    @Mapping(target = "reviewCount", ignore = true)
    @Mapping(target = "isActive", ignore = true)
    @Mapping(target = "deletedAt", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "images", ignore = true)
    @Mapping(target = "variants", ignore = true)
    Product toEntity(ProductRequest request);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "uuidId", ignore = true)
    @Mapping(target = "subcategory", ignore = true)
    @Mapping(target = "basePrice", ignore = true)
    @Mapping(target = "rating", ignore = true)
    @Mapping(target = "reviewCount", ignore = true)
    @Mapping(target = "isActive", ignore = true)
    @Mapping(target = "deletedAt", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "images", ignore = true)
    @Mapping(target = "variants", ignore = true)
    void updateEntity(ProductRequest request, @MappingTarget Product product);


    // Entity -> Response (Product listing)
    @Mapping(target = "variants", ignore = true)
    ProductResponse toResponse(Product product);


    // Entity -> Response (Product detail)
    ProductResponse toDetailResponse(Product product);

    @Mapping(target = "thumbnailUrl",
            expression = "java(product.getImages() != null && !product.getImages().isEmpty() ? product.getImages().get(0).getImageUrl() : null)"
    )
    @Mapping(target = "departmentName", source = "subcategory.category.department.name")
    @Mapping(target = "categoryName", source = "subcategory.category.name")
    @Mapping(target = "subcategoryName", source = "subcategory.name")
    AdminDeletedProductResponse toDeletedResponse(Product product);
}
