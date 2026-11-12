package com.ma.backend.modules.catalog.service;

import com.ma.backend.modules.catalog.dto.request.ProductFilterRequest;
import com.ma.backend.modules.catalog.dto.request.ProductImageRequest;
import com.ma.backend.modules.catalog.dto.request.ProductRequest;
import com.ma.backend.modules.catalog.dto.request.ProductVariantRequest;
import com.ma.backend.modules.catalog.dto.response.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

public interface ProductService {
    // Product
    ProductResponse createProduct(ProductRequest request);
    ProductResponse updateProduct(Integer id, ProductRequest request);
    void updateProductStatus(Integer id, boolean isActive);
    void deleteProduct(Integer id);
    ProductResponse getProduct(Integer id);
    Page<ProductResponse> getProducts(ProductFilterRequest filter, Pageable pageable);
    DepartmentProductResponse getProductsByDepartmentId(UUID departmentId);
    HomePageProductResponse getProductsForHomepage();

    // ProductImage
    List<ProductImageResponse> addImages(Integer productId, List<ProductImageRequest> request);
    ProductImageResponse updateImage(UUID id, ProductImageRequest request);
    void removeImage(UUID id);

    // ProductVariant
    ProductVariantResponse addVariant(Integer productId, ProductVariantRequest request);
    ProductVariantResponse updateVariant(UUID id, ProductVariantRequest request);
    void removeVariant(UUID id);

    // Get size
    List<String> getAvailableSizes();
}
