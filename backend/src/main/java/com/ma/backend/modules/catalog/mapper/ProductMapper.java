package com.ma.backend.modules.catalog.mapper;

import com.ma.backend.modules.catalog.dto.request.ProductRequest;
import com.ma.backend.modules.catalog.dto.response.ProductResponse;
import com.ma.backend.modules.catalog.entity.Product;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;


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
    Product toEntity(ProductRequest request);


    // Entity -> Response (Product listing)
    @Mapping(target = "images", ignore = true)
    @Mapping(target = "subcategory", ignore = true)
    ProductResponse toResponse(Product product);


    // Entity -> Response (Product detail)
    ProductResponse toDetailResponse(Product product);
}
