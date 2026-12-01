package com.ma.backend.modules.catalog.service;

import com.ma.backend.modules.catalog.dto.request.*;
import com.ma.backend.modules.catalog.dto.response.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

public interface ProductService {
    // Product
    ProductResponse createProduct(ProductRequest request, List<MultipartFile> images);
    ProductResponse updateProduct(Integer id, ProductRequest request);
    void updateProductStatus(Integer id, boolean isActive);
    void deleteProduct(Integer id);
    ProductResponse getProduct(Integer id, boolean publicAccess);
    Page<ProductResponse> getProducts(ProductFilterRequest filter, Pageable pageable, boolean publicAccess);
    DepartmentProductResponse getProductsByDepartmentId(UUID departmentId, int size);
    HomePageProductResponse getProductsForHomepage(int size);

    // ProductImage
    List<ProductImageResponse> addImages(Integer productId, List<MultipartFile> images);
    void removeImage(UUID id);
    void reorderProductImages(Integer productId, ReorderRequest request);

    // ProductVariant
    ProductVariantResponse addVariant(Integer productId, ProductVariantRequest request);
    ProductVariantResponse updateVariant(UUID id, UpdateProductVariantRequest request);
    void adjustStock(UUID variantId, StockAdjustmentRequest request);
    void removeVariant(UUID id);

    Page<ProductVariantResponse> getDeletedVariants(String searchTerm, Pageable pageable);
    void restoreVariant(UUID variantId);
    void hardDeleteVariant(UUID variantId);
    DeletedCountResponse clearDeletedVariants();

    // Get size
    List<String> getAvailableSizes();

    Page<AdminDeletedProductResponse> getDeletedProducts(AdminDeletedProductFilterRequest filter, Pageable pageable);
    void restoreProduct(Integer productId);
    void hardDeleteProduct(Integer productId);
    DeletedCountResponse clearDeletedProducts();
}
