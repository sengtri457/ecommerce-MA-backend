package com.ma.backend.modules.catalog.controller.admin;

import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.catalog.dto.request.CategoryRequest;
import com.ma.backend.modules.catalog.dto.request.DepartmentRequest;
import com.ma.backend.modules.catalog.dto.request.ReorderRequest;
import com.ma.backend.modules.catalog.dto.request.SubcategoryRequest;
import com.ma.backend.modules.catalog.dto.response.CategoryResponse;
import com.ma.backend.modules.catalog.dto.response.DepartmentResponse;
import com.ma.backend.modules.catalog.dto.response.SubcategoryResponse;
import com.ma.backend.modules.catalog.service.CatalogService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminCatalogController {

    private final CatalogService catalogService;

    @GetMapping("/taxonomy/tree")
    public ResponseEntity<SuccessResponse<List<DepartmentResponse>>> getTaxonomyTree() {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Taxonomy tree retrieved successfully",
                        catalogService.getTaxonomyTree()
                )
        );
    }

    @PostMapping("/departments")
    public ResponseEntity<SuccessResponse<DepartmentResponse>> createDepartment(
            @Valid @RequestBody DepartmentRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponseUtil.success(
                        HttpStatus.CREATED,
                        "Department created successfully",
                        catalogService.createDepartment(request)
                )
        );
    }

    @PutMapping("/departments/{id}")
    public ResponseEntity<SuccessResponse<DepartmentResponse>> updateDepartment(
            @PathVariable UUID id,
            @Valid @RequestBody DepartmentRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Department updated successfully",
                        catalogService.updateDepartment(id, request)
                )
        );
    }

    @DeleteMapping("/departments/{id}")
    public ResponseEntity<Void> deleteDepartment(
            @PathVariable UUID id
    ) {
        catalogService.deleteDepartment(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/departments/reorder")
    public ResponseEntity<Void> reorderDepartment(
            @Valid @RequestBody ReorderRequest request
    ){
        catalogService.reorderDepartments(request);
        return ResponseEntity.noContent().build();
    }





    @PostMapping("/categories")
    public ResponseEntity<SuccessResponse<CategoryResponse>> createCategory(
            @Valid @RequestBody CategoryRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponseUtil.success(
                        HttpStatus.CREATED,
                        "Category created successfully",
                        catalogService.createCategory(request)
                )
        );
    }

    @PutMapping("/categories/{id}")
    public ResponseEntity<SuccessResponse<CategoryResponse>> updateCategory(
            @PathVariable UUID id,
            @Valid @RequestBody CategoryRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Category updated successfully",
                        catalogService.updateCategory(id, request)
                )
        );
    }

    @DeleteMapping("/categories/{id}")
    public ResponseEntity<Void> deleteCategory(
            @PathVariable UUID id
    ) {
        catalogService.deleteCategory(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/categories/reorder/{departmentId}")
    public ResponseEntity<Void> reorderCategory(
            @PathVariable UUID departmentId,
            @Valid @RequestBody ReorderRequest request
    ) {
        catalogService.reorderCategories(departmentId, request);
        return ResponseEntity.noContent().build();
    }




    @PostMapping("/subcategories")
    public ResponseEntity<SuccessResponse<SubcategoryResponse>> createSubcategory(
            @Valid @RequestBody SubcategoryRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponseUtil.success(
                        HttpStatus.CREATED,
                        "Subcategory created successfully",
                        catalogService.createSubcategory(request)
                )
        );
    }

    @PutMapping("/subcategories/{id}")
    public ResponseEntity<SuccessResponse<SubcategoryResponse>> updateSubcategory(
            @PathVariable UUID id,
            @Valid @RequestBody SubcategoryRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Subcategory updated successfully",
                        catalogService.updateSubcategory(id, request)
                )
        );
    }

    @DeleteMapping("/subcategories/{id}")
    public ResponseEntity<Void> deleteSubcategory(
            @PathVariable UUID id
    ) {
        catalogService.deleteSubcategory(id);
        return ResponseEntity.noContent().build();
    }
}
