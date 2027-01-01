package com.ma.backend.modules.catalog.service.impl;

import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.util.SlugUtils;
import com.ma.backend.modules.catalog.dto.request.CategoryRequest;
import com.ma.backend.modules.catalog.dto.request.DepartmentRequest;
import com.ma.backend.modules.catalog.dto.request.ReorderRequest;
import com.ma.backend.modules.catalog.dto.request.SubcategoryRequest;
import com.ma.backend.modules.catalog.dto.response.CategoryResponse;
import com.ma.backend.modules.catalog.dto.response.DepartmentResponse;
import com.ma.backend.modules.catalog.dto.response.SubcategoryResponse;
import com.ma.backend.modules.catalog.entity.Category;
import com.ma.backend.modules.catalog.entity.Department;
import com.ma.backend.modules.catalog.entity.Subcategory;
import com.ma.backend.modules.catalog.mapper.CategoryMapper;
import com.ma.backend.modules.catalog.mapper.DepartmentMapper;
import com.ma.backend.modules.catalog.mapper.SubcategoryMapper;
import com.ma.backend.modules.catalog.repository.CategoryRepository;
import com.ma.backend.modules.catalog.repository.DepartmentRepository;
import com.ma.backend.modules.catalog.repository.ProductRepository;
import com.ma.backend.modules.catalog.repository.SubcategoryRepository;
import com.ma.backend.modules.catalog.service.CatalogService;
import com.ma.backend.modules.catalog.util.DisplayOrderUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class CatalogServiceImpl implements CatalogService {

    private final DepartmentRepository departmentRepository;
    private final CategoryRepository categoryRepository;
    private final SubcategoryRepository subcategoryRepository;
    private final ProductRepository productRepository;

    private final DepartmentMapper departmentMapper;
    private final CategoryMapper categoryMapper;
    private final SubcategoryMapper subcategoryMapper;

    @Override
    @Transactional
    public DepartmentResponse createDepartment(DepartmentRequest request) {

        Department department = departmentMapper.toEntity(request);

        String slug = SlugUtils.generate(request.name(), request.slug());
        validateSlug(slug, null);

        department.setSlug(slug);

        List<Department> departments = departmentRepository.findAllByOrderByDisplayOrderAsc();
        department.setDisplayOrder(DisplayOrderUtil.nextOrder(departments, Department::getDisplayOrder));

        Department created = departmentRepository.save(department);

        return departmentMapper.toResponse(created);
    }

    @Override
    @Transactional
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
    @Transactional
    public void deleteDepartment(UUID id) {
        Department existingDepartment = departmentRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Department with id: " + id + " not found")
        );

        if (categoryRepository.existsByDepartmentId(existingDepartment.getId())) {
            throw new ConflictException("Cannot delete a department that still contains categories.");
        }

        departmentRepository.delete(existingDepartment);

        List<Department> departments = departmentRepository.findAllByOrderByDisplayOrderAsc();
        DisplayOrderUtil.normalize(departments, Department::setDisplayOrder);
    }

    @Override
    public List<DepartmentResponse> getDepartments() {
        List<Department> departments = departmentRepository.findAllByOrderByDisplayOrderAsc();
        return departments.stream().map(departmentMapper::toResponse).toList();
    }

    @Override
    public List<DepartmentResponse> getTaxonomyTree() {
        Map<UUID, List<CategoryResponse>> categoriesByDepartment = categoryRepository
                .findWithSubcategoriesByOrderByDisplayOrderAsc().stream()
                .collect(Collectors.groupingBy(
                        category -> category.getDepartment().getId(),
                        Collectors.mapping(categoryMapper::toResponseWithSubcategories, Collectors.toList())
                ));

        return departmentRepository.findAllByOrderByDisplayOrderAsc().stream()
                .map(department -> new DepartmentResponse(
                        department.getId(),
                        department.getSlug(),
                        department.getName(),
                        department.getIconUrl(),
                        department.getDisplayOrder(),
                        categoriesByDepartment.getOrDefault(department.getId(), List.of())
                ))
                .toList();
    }

    @Override
    @Transactional
    public void reorderDepartments(ReorderRequest request) {
        List<Department> departments = departmentRepository.findAllByOrderByDisplayOrderAsc();

        DisplayOrderUtil.reorder(
                departments,
                request.orderedIds(),
                Department::getId,
                Department::setDisplayOrder
        );
    }

    private void validateSlug(String slug, UUID currentId) {
        boolean exists = currentId == null
                ? departmentRepository.existsBySlug(slug)
                : departmentRepository.existsBySlugAndIdNot(slug, currentId);

        if (exists) {
            throw new ConflictException("Department slug already exists.");
        }
    }





    @Override
    @Transactional
    public CategoryResponse createCategory(CategoryRequest request) {

        Department department = departmentRepository.findById(request.departmentId()).orElseThrow(
                () -> new ResourceNotFoundException("Department with id: " + request.departmentId() + " not found")
        );

        Category category = categoryMapper.toEntity(request);
        category.setDepartment(department);

        String slug = SlugUtils.generate(request.name(), request.slug());
        validateCategorySlug(slug, department.getId(), null);

        category.setSlug(slug);

        List<Category> categories = categoryRepository.findByDepartmentIdOrderByDisplayOrderAsc(department.getId());
        category.setDisplayOrder(DisplayOrderUtil.nextOrder(categories, Category::getDisplayOrder));

        Category created = categoryRepository.save(category);

        return categoryMapper.toResponse(created);
    }

    @Override
    @Transactional
    public CategoryResponse updateCategory(UUID id, CategoryRequest request) {

        Category existingCategory = categoryRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Category with id: " + id + " not found")
        );

        categoryMapper.toUpdateEntity(request, existingCategory);

        if (
                !Objects.equals(
                        request.departmentId(),
                        existingCategory.getDepartment().getId()
                )
        ) {
            Department department = departmentRepository.findById(request.departmentId()).orElseThrow(
                    () -> new ResourceNotFoundException("Department with id: " + request.departmentId() + " not found")
            );

            existingCategory.setDepartment(department);
        }

        // Only change slug when admin explicitly provides one.
        if (request.slug() != null && !request.slug().isBlank()) {
            String slug = SlugUtils.generate(request.name(), request.slug());
            validateCategorySlug(slug, existingCategory.getDepartment().getId(), id);
            existingCategory.setSlug(slug);
        }

        return categoryMapper.toResponse(existingCategory);
    }

    @Override
    @Transactional
    public void deleteCategory(UUID id) {
        Category category = categoryRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Category with id: " + id + " not found")
        );

        if (subcategoryRepository.existsByCategoryId(category.getId())) {
            throw new ConflictException("Cannot delete a category that still contains subcategories.");
        }

        categoryRepository.delete(category);

        List<Category> categories = categoryRepository
                .findByDepartmentIdOrderByDisplayOrderAsc(
                        category.getDepartment().getId()
                );
        DisplayOrderUtil.normalize(categories, Category::setDisplayOrder);
    }

    @Override
    public CategoryResponse getCategory(UUID id) {
        Category category = categoryRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Category with id: " + id + " not found")
        );

        return categoryMapper.toResponseWithSubcategories(category);
    }

    @Override
    public List<CategoryResponse> getCategories() {
        List<Category> categories = categoryRepository.findByOrderByDisplayOrderAsc();
        return categories.stream().map(categoryMapper::toResponse).toList();
    }

    @Override
    public List<CategoryResponse> getCategoriesByDepartmentId(UUID departmentId) {
        List<Category> categories = categoryRepository.findByDepartmentIdOrderByDisplayOrderAsc(departmentId);
        return categories.stream().map(categoryMapper::toResponse).toList();
    }

    @Override
    @Transactional
    public void reorderCategories(UUID departmentId, ReorderRequest request) {
        departmentRepository.findById(departmentId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Department not found")
                );

        List<Category> categories = categoryRepository.findByDepartmentIdOrderByDisplayOrderAsc(departmentId);

        DisplayOrderUtil.reorder(
                categories,
                request.orderedIds(),
                Category::getId,
                Category::setDisplayOrder
        );
    }

    private void validateCategorySlug(String slug, UUID departmentId, UUID currentId) {
        boolean exists = currentId == null
                ? categoryRepository.existsByDepartmentIdAndSlug(departmentId, slug)
                : categoryRepository.existsByDepartmentIdAndSlugAndIdNot(departmentId, slug, currentId);

        if (exists) {
            throw new ConflictException("Category slug already exists in this department.");
        }
    }




    @Override
    @Transactional
    public SubcategoryResponse createSubcategory(SubcategoryRequest request) {
        Category category = categoryRepository.findById(request.categoryId()).orElseThrow(
                () -> new ResourceNotFoundException("Category with id: " + request.categoryId() + " not found")
        );

        Subcategory subcategory = subcategoryMapper.toEntity(request);
        subcategory.setCategory(category);

        String slug = SlugUtils.generate(request.name(), request.slug());
        validateSubcategorySlug(slug, request.categoryId(), null);

        subcategory.setSlug(slug);
        Subcategory created = subcategoryRepository.save(subcategory);

        return subcategoryMapper.toResponse(created);
    }

    @Override
    @Transactional
    public SubcategoryResponse updateSubcategory(UUID id, SubcategoryRequest request) {
        Subcategory existingSubcategory = subcategoryRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Subcategory with id: " + id + " not found")
        );
        subcategoryMapper.toUpdateEntity(request, existingSubcategory);

        if (
                !Objects.equals(
                        request.categoryId(),
                        existingSubcategory.getCategory().getId()
                )
        ) {
            Category category = categoryRepository.findById(request.categoryId()).orElseThrow(
                    () -> new ResourceNotFoundException("Category with id: " + request.categoryId() + " not found")
            );
            existingSubcategory.setCategory(category);
        }

        // Only change slug when admin explicitly provides one.
        if (request.slug() != null && !request.slug().isBlank()) {
            String slug = SlugUtils.generate(request.name(), request.slug());
            existingSubcategory.setSlug(slug);
        }

        // Always validate against the current parent category.
        validateSubcategorySlug(
                existingSubcategory.getSlug(),
                existingSubcategory.getCategory().getId(),
                id
        );

        return subcategoryMapper.toResponse(existingSubcategory);
    }

    @Override
    @Transactional
    public void deleteSubcategory(UUID id) {
        Subcategory subcategory = subcategoryRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Subcategory with id: " + id + " not found")
        );

        if (productRepository.existsBySubcategoryId(id)) {
            throw new ConflictException("Cannot delete a subcategory that still contains products.");
        }

        subcategoryRepository.delete(subcategory);
    }

    @Override
    public List<SubcategoryResponse> getSubcategories() {
        List<Subcategory> subcategories = subcategoryRepository.findAll();
        return subcategories.stream().map(subcategoryMapper::toResponse).toList();
    }

    @Override
    public List<SubcategoryResponse> getSubcategoriesByCategoryId(UUID categoryId) {
        List<Subcategory> subcategories = subcategoryRepository.findByCategoryId(categoryId);
        return subcategories.stream().map(subcategoryMapper::toResponse).toList();
    }

    private void validateSubcategorySlug(
            String slug,
            UUID categoryId,
            UUID currentId
    ) {
        boolean exists = currentId == null
                ? subcategoryRepository.existsByCategoryIdAndSlug(categoryId, slug)
                : subcategoryRepository.existsByCategoryIdAndSlugAndIdNot(
                categoryId, slug, currentId
        );

        if (exists) {
            throw new ConflictException("Subcategory slug already exists in this category.");
        }
    }
}
