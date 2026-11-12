package com.ma.backend.modules.catalog.service.impl;

import com.ma.backend.modules.catalog.dto.request.ProductFilterRequest;
import com.ma.backend.modules.catalog.dto.request.ProductImageRequest;
import com.ma.backend.modules.catalog.dto.request.ProductRequest;
import com.ma.backend.modules.catalog.dto.request.ProductVariantRequest;
import com.ma.backend.modules.catalog.dto.response.*;
import com.ma.backend.modules.catalog.mapper.ProductImageMapper;
import com.ma.backend.modules.catalog.mapper.ProductMapper;
import com.ma.backend.modules.catalog.mapper.ProductVariantMapper;
import com.ma.backend.modules.catalog.repository.ProductImageRepository;
import com.ma.backend.modules.catalog.repository.ProductRepository;
import com.ma.backend.modules.catalog.repository.ProductVariantRepository;
import com.ma.backend.modules.catalog.service.ProductService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService {

    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final ProductVariantRepository productVariantRepository;

    private final ProductMapper productMapper;
    private final ProductImageMapper productImageMapper;
    private final ProductVariantMapper productVariantMapper;

    @Override
    public ProductResponse createProduct(ProductRequest request) {
        return null;
    }

    @Override
    public ProductResponse updateProduct(Integer id, ProductRequest request) {
        return null;
    }

    @Override
    public void updateProductStatus(Integer id, boolean isActive) {

    }

    @Override
    public void deleteProduct(Integer id) {

    }

    @Override
    public ProductResponse getProduct(Integer id) {
        return null;
    }

    @Override
    public Page<ProductResponse> getProducts(ProductFilterRequest filter, Pageable pageable) {
        return null;
    }

    @Override
    public DepartmentProductResponse getProductsByDepartmentId(UUID departmentId) {
        return null;
    }

    @Override
    public HomePageProductResponse getProductsForHomepage() {
        return null;
    }

    @Override
    public List<ProductImageResponse> addImages(Integer productId, List<ProductImageRequest> request) {
        return List.of();
    }

    @Override
    public ProductImageResponse updateImage(UUID id, ProductImageRequest request) {
        return null;
    }

    @Override
    public void removeImage(UUID id) {

    }

    @Override
    public ProductVariantResponse addVariant(Integer productId, ProductVariantRequest request) {
        return null;
    }

    @Override
    public ProductVariantResponse updateVariant(UUID id, ProductVariantRequest request) {
        return null;
    }

    @Override
    public void removeVariant(UUID id) {

    }

    @Override
    public List<String> getAvailableSizes() {
        return List.of();
    }
}
