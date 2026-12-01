package com.ma.backend.modules.catalog.controller.admin;

import com.ma.backend.common.response.PaginationResponse;
import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.catalog.dto.request.*;
import com.ma.backend.modules.catalog.dto.response.*;
import com.ma.backend.modules.catalog.service.ProductService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminProductController {

    private final ProductService productService;

    // PRODUCTS
    @GetMapping("/products")
    public ResponseEntity<PaginationResponse<List<ProductResponse>>> getProducts(
            @Valid @ModelAttribute ProductFilterRequest filter,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.pagination(
                        "Products retrieved successfully",
                        productService.getProducts(filter, pageable, false)
                )
        );
    }

    @GetMapping("/products/{id}")
    public ResponseEntity<SuccessResponse<ProductResponse>> getProduct(
            @PathVariable Integer id
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Product retrieved successfully",
                        productService.getProduct(id, false)
                )
        );
    }

    @PostMapping(value = "/products", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<SuccessResponse<ProductResponse>> createProduct(
            @Valid @ModelAttribute ProductMultipartRequest multipartRequest
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponseUtil.success(
                        HttpStatus.CREATED,
                        "Product created successfully",
                        productService.createProduct(
                                multipartRequest.getProduct(),
                                multipartRequest.getImages()
                        )
                )
        );
    }

    @PutMapping("/products/{id}")
    public ResponseEntity<SuccessResponse<ProductResponse>> updateProduct(
            @PathVariable Integer id,
            @Valid @RequestBody ProductRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Product updated successfully",
                        productService.updateProduct(id, request)
                )
        );
    }

    @PatchMapping("/products/{id}/status")
    public ResponseEntity<Void> updateProductStatus(
            @PathVariable Integer id,
            @RequestParam boolean isActive
    ) {
        productService.updateProductStatus(id, isActive);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/products/{id}")
    public ResponseEntity<Void> deleteProduct(
            @PathVariable Integer id
    ) {
        productService.deleteProduct(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/products/deleted")
    public ResponseEntity<PaginationResponse<List<AdminDeletedProductResponse>>> getDeletedProducts(
            @Valid @ModelAttribute AdminDeletedProductFilterRequest filter,
            @PageableDefault(size = 20, sort = "deletedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.pagination(
                        "Deleted products retrieved successfully",
                        productService.getDeletedProducts(filter, pageable)
                )
        );
    }

    @PatchMapping("/products/{id}/restore")
    public ResponseEntity<Void> restoreProduct(
            @PathVariable Integer id
    ) {
        productService.restoreProduct(id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/products/{id}/permanent")
    public ResponseEntity<Void> hardDeleteProduct(
            @PathVariable Integer id
    ) {
        productService.hardDeleteProduct(id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/products/deleted")
    public ResponseEntity<SuccessResponse<DeletedCountResponse>> clearDeletedProducts() {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Deleted products cleared successfully",
                        productService.clearDeletedProducts()
                )
        );
    }

    // PRODUCT IMAGES
    @PostMapping(value = "/products/{productId}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<SuccessResponse<List<ProductImageResponse>>> addImages(
            @PathVariable Integer productId,
            @RequestPart("images") List<MultipartFile> images
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponseUtil.success(
                        HttpStatus.CREATED,
                        "Product images added successfully",
                        productService.addImages(productId, images)
                )
        );
    }

    @DeleteMapping("/products/images/{id}")
    public ResponseEntity<Void> removeImage(
            @PathVariable UUID id
    ) {
        productService.removeImage(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/products/{productId}/images/reorder")
    public ResponseEntity<Void> reorderProductImages(
            @PathVariable Integer productId,
            @Valid @RequestBody ReorderRequest request
    ) {
        productService.reorderProductImages(productId, request);
        return ResponseEntity.noContent().build();
    }

    // PRODUCT VARIANTS
    @PostMapping("/products/{productId}/variants")
    public ResponseEntity<SuccessResponse<ProductVariantResponse>> addVariant(
            @PathVariable Integer productId,
            @Valid @RequestBody ProductVariantRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponseUtil.success(
                        HttpStatus.CREATED,
                        "Product variant added successfully",
                        productService.addVariant(productId, request)
                )
        );
    }

    @PutMapping("/products/variants/{id}")
    public ResponseEntity<SuccessResponse<ProductVariantResponse>> updateVariant(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateProductVariantRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Product variant updated successfully",
                        productService.updateVariant(id, request)
                )
        );
    }

    @PatchMapping("/products/variants/{variantId}/stock")
    public ResponseEntity<Void> adjustStock(
            @PathVariable UUID variantId,
            @Valid @RequestBody StockAdjustmentRequest request
    ) {
        productService.adjustStock(variantId, request);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/products/variants/{id}")
    public ResponseEntity<Void> removeVariant(
            @PathVariable UUID id
    ) {
        productService.removeVariant(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/products/variants/deleted")
    public ResponseEntity<PaginationResponse<List<ProductVariantResponse>>> getDeletedVariants(
            @RequestParam(required = false) String searchTerm,
            @PageableDefault(size = 20, sort = "deletedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.pagination(
                        "Deleted product variants retrieved successfully",
                        productService.getDeletedVariants(searchTerm, pageable)
                )
        );
    }

    @PatchMapping("/products/variants/{id}/restore")
    public ResponseEntity<Void> restoreVariant(
            @PathVariable UUID id
    ) {
        productService.restoreVariant(id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/products/variants/{id}/permanent")
    public ResponseEntity<Void> hardDeleteVariant(
            @PathVariable UUID id
    ) {
        productService.hardDeleteVariant(id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/products/variants/deleted")
    public ResponseEntity<SuccessResponse<DeletedCountResponse>> clearDeletedVariants() {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Deleted product variants cleared successfully",

                        productService.clearDeletedVariants()
                )
        );
    }
}
