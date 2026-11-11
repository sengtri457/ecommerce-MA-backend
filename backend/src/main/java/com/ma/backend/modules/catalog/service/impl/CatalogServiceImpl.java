package com.ma.backend.modules.catalog.service.impl;

import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.util.SlugUtils;
import com.ma.backend.modules.catalog.dto.request.CategoryRequest;
import com.ma.backend.modules.catalog.dto.request.DepartmentRequest;
import com.ma.backend.modules.catalog.dto.request.SubcategoryRequest;
import com.ma.backend.modules.catalog.dto.response.CategoryResponse;
import com.ma.backend.modules.catalog.dto.response.DepartmentResponse;
import com.ma.backend.modules.catalog.dto.response.SubcategoryResponse;
import com.ma.backend.modules.catalog.entity.Department;
import com.ma.backend.modules.catalog.mapper.CategoryMapper;
import com.ma.backend.modules.catalog.mapper.DepartmentMapper;
import com.ma.backend.modules.catalog.mapper.SubcategoryMapper;
import com.ma.backend.modules.catalog.repository.CategoryRepository;
import com.ma.backend.modules.catalog.repository.DepartmentRepository;
import com.ma.backend.modules.catalog.repository.SubcategoryRepository;
import com.ma.backend.modules.catalog.service.CatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CatalogServiceImpl implements CatalogService {

    private final DepartmentRepository departmentRepository;
    private final CategoryRepository categoryRepository;
    private final SubcategoryRepository subcategoryRepository;

    private final DepartmentMapper departmentMapper;
    private final CategoryMapper categoryMapper;
    private final SubcategoryMapper subcategoryMapper;

    // DEPARTMENT SERVICE
    @Override
    public DepartmentResponse createDepartment(DepartmentRequest request) {

        Department department = departmentMapper.toEntity(request);

        // validate slug before create department
        String slug = SlugUtils.generate(request.name(), request.slug());
        validateSlug(slug, null);

        department.setSlug(slug);

        Department created = departmentRepository.save(department);

        return departmentMapper.toResponse(created);
    }

    @Override
    public DepartmentResponse updateDepartment(UUID id, DepartmentRequest request) {

        Department existingDepartment = departmentRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Department with id: " + id + " not found")
        );

        departmentMapper.updateEntity(request, existingDepartment);

        // Only change slug when admin explicitly provides one.
        if (request.slug() != null && !request.slug().isBlank()) {
            String slug = SlugUtils.generate(request.name(), request.slug());
            validateSlug(slug, id);
            existingDepartment.setSlug(slug);
        }

        return departmentMapper.toResponse(existingDepartment);
    }

    @Override
    public void deleteDepartment(UUID id) {
        Department existingDepartment = departmentRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Department with id: " + id + " not found")
        );

        // Check whether this department has categories before deleting
        if (categoryRepository.existsByDepartmentId(existingDepartment.getId())) {
            throw new ConflictException("Cannot delete a department that still contains categories.");
        }

        departmentRepository.delete(existingDepartment);
    }

    @Override
    public List<DepartmentResponse> getDepartments() {
        List<Department> departments = departmentRepository.findAll();
        return departments.stream().map(departmentMapper::toResponse).toList();
    }

    private void validateSlug(String slug, UUID currentId) {
        boolean exists = currentId == null
                ? departmentRepository.existsBySlug(slug)
                : departmentRepository.existsBySlugAndIdNot(slug, currentId);

        if (exists) {
            throw new ConflictException("Department slug already exists.");
        }
    }





    // CATEGORY SERVICE
    @Override
    public CategoryResponse createCategory(CategoryRequest request) {
        return null;
    }

    @Override
    public CategoryResponse updateCategory(UUID id, CategoryRequest request) {
        return null;
    }

    @Override
    public void deleteCategory(UUID id) {

    }

    @Override
    public CategoryResponse getCategory(UUID id) {
        return null;
    }

    @Override
    public List<CategoryResponse> getCategories() {
        return List.of();
    }

    @Override
    public List<CategoryResponse> getCategoriesByDepartmentId(UUID departmentId) {
        return List.of();
    }





    // SUBCATEGORY SERVICE
    @Override
    public SubcategoryResponse createSubcategory(SubcategoryRequest request) {
        return null;
    }

    @Override
    public SubcategoryResponse updateSubcategory(UUID id, SubcategoryRequest request) {
        return null;
    }

    @Override
    public void deleteSubcategory(UUID id) {

    }

    @Override
    public List<SubcategoryResponse> getSubcategories() {
        return List.of();
    }

    @Override
    public List<SubcategoryResponse> getSubcategoriesByCategoryId(UUID categoryId) {
        return List.of();
    }




    // SIZES SERVICE FOR FILTER DISPLAY
    @Override
    public List<String> getAvailableSizes() {
        return List.of();
    }
}
