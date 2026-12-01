package com.ma.backend.modules.catalog.service;

import com.ma.backend.modules.catalog.dto.request.CategoryRequest;
import com.ma.backend.modules.catalog.dto.request.DepartmentRequest;
import com.ma.backend.modules.catalog.dto.request.ReorderRequest;
import com.ma.backend.modules.catalog.dto.request.SubcategoryRequest;
import com.ma.backend.modules.catalog.dto.response.CategoryResponse;
import com.ma.backend.modules.catalog.dto.response.DepartmentResponse;
import com.ma.backend.modules.catalog.dto.response.SubcategoryResponse;

import java.util.List;
import java.util.UUID;

public interface CatalogService {

    // Department
    DepartmentResponse createDepartment(DepartmentRequest request);
    DepartmentResponse updateDepartment(UUID id, DepartmentRequest request);
    void deleteDepartment(UUID id);
    List<DepartmentResponse> getDepartments();
    void reorderDepartments(ReorderRequest request);

    // Category
    CategoryResponse createCategory(CategoryRequest request);
    CategoryResponse updateCategory(UUID id, CategoryRequest request);
    void deleteCategory(UUID id);
    CategoryResponse getCategory(UUID id);
    List<CategoryResponse> getCategories();
    List<CategoryResponse> getCategoriesByDepartmentId(UUID departmentId);
    void reorderCategories(UUID departmentId, ReorderRequest request);

    // Subcategory
    SubcategoryResponse createSubcategory(SubcategoryRequest request);
    SubcategoryResponse updateSubcategory(UUID id, SubcategoryRequest request);
    void deleteSubcategory(UUID id);
    List<SubcategoryResponse> getSubcategories();
    List<SubcategoryResponse> getSubcategoriesByCategoryId(UUID categoryId);
}
