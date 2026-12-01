package com.ma.backend.modules.catalog.controller.publicapi;

import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.catalog.dto.response.CategoryResponse;
import com.ma.backend.modules.catalog.dto.response.DepartmentResponse;
import com.ma.backend.modules.catalog.dto.response.SubcategoryResponse;
import com.ma.backend.modules.catalog.service.CatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/catalog")
@RequiredArgsConstructor
public class PublicTaxonomyController {

    private final CatalogService catalogService;

    // DEPARTMENTS
    @GetMapping("/departments")
    public ResponseEntity<SuccessResponse<List<DepartmentResponse>>> getDepartments() {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Departments retrieved successfully",
                        catalogService.getDepartments()
                )
        );
    }





    // CATEGORIES
    @GetMapping("/categories")
    public ResponseEntity<SuccessResponse<List<CategoryResponse>>> getCategories() {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Categories retrieved successfully",
                        catalogService.getCategories()
                )
        );
    }

    @GetMapping("/categories/{categoryId}")
    public ResponseEntity<SuccessResponse<CategoryResponse>> getCategory(
            @PathVariable UUID categoryId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Category retrieved successfully",
                        catalogService.getCategory(categoryId)
                )
        );
    }

    @GetMapping("/departments/{departmentId}/categories")
    public ResponseEntity<SuccessResponse<List<CategoryResponse>>> getCategoriesByDepartment(
            @PathVariable UUID departmentId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Categories retrieved successfully",
                        catalogService.getCategoriesByDepartmentId(departmentId)
                )
        );
    }






    // SUBCATEGORIES
    @GetMapping("/subcategories")
    public ResponseEntity<SuccessResponse<List<SubcategoryResponse>>> getSubcategories() {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Subcategories retrieved successfully",
                        catalogService.getSubcategories()
                )
        );
    }

    @GetMapping("/categories/{categoryId}/subcategories")
    public ResponseEntity<SuccessResponse<List<SubcategoryResponse>>> getSubcategoriesByCategory(
            @PathVariable UUID categoryId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Subcategories retrieved successfully",
                        catalogService.getSubcategoriesByCategoryId(categoryId)
                )
        );
    }
}
