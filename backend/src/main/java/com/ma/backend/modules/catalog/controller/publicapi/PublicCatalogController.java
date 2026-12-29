package com.ma.backend.modules.catalog.controller.publicapi;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.response.PaginationResponse;
import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.catalog.dto.request.ProductFilterRequest;
import com.ma.backend.modules.catalog.dto.response.DepartmentProductResponse;
import com.ma.backend.modules.catalog.dto.response.HomePageProductResponse;
import com.ma.backend.modules.catalog.dto.response.ProductResponse;
import com.ma.backend.modules.catalog.service.ProductService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/catalog")
@RequiredArgsConstructor
public class PublicCatalogController {

    private final ProductService productService;

    @GetMapping("/products")
    public ResponseEntity<PaginationResponse<List<ProductResponse>>> getProducts(
            @Valid @ModelAttribute ProductFilterRequest filter,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.pagination(
                        "Products retrieved successfully",
                        productService.getProducts(filter, pageable, true)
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
                        productService.getProduct(id, true)
                )
        );
    }

    @GetMapping("/departments/{departmentId}/products")
    public ResponseEntity<SuccessResponse<DepartmentProductResponse>> getProductsByDepartment(
            @PathVariable UUID departmentId,
            @RequestParam(defaultValue = "4") int size
    ) {
        validatePositiveSize(size);
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Department products retrieved successfully",
                        productService.getProductsByDepartmentId(departmentId, size)
                )
        );
    }

    @GetMapping("/products/homepage")
    public ResponseEntity<SuccessResponse<HomePageProductResponse>> getProductsForHomepage(
            @RequestParam(defaultValue = "4") int size
    ) {
        validatePositiveSize(size);
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Homepage products retrieved successfully",
                        productService.getProductsForHomepage(size)
                )
        );
    }

    @GetMapping("/sizes")
    public ResponseEntity<SuccessResponse<List<String>>> getAvailableSizes() {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Available sizes retrieved successfully",
                        productService.getAvailableSizes()
                )
        );
    }

    @GetMapping("/colors")
    public ResponseEntity<SuccessResponse<List<String>>> getAvailableColors() {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Available colors retrieved successfully",
                        productService.getAvailableColors()
                )
        );
    }

    private void validatePositiveSize(int size) {
        if (size < 1) {
            throw new BadRequestException("Size must be at least 1.");
        }
    }
}
