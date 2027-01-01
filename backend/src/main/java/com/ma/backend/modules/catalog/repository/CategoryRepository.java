package com.ma.backend.modules.catalog.repository;

import com.ma.backend.modules.catalog.entity.Category;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    List<Category> findByDepartmentIdOrderByDisplayOrderAsc(UUID departmentId);

    boolean existsByDepartmentId(UUID departmentId);

    boolean existsByDepartmentIdAndSlug(UUID departmentId, String slug);

    boolean existsByDepartmentIdAndSlugAndIdNot(UUID departmentId, String slug, UUID id);

    List<Category> findByOrderByDisplayOrderAsc();

    @EntityGraph(attributePaths = "subcategories")
    List<Category> findWithSubcategoriesByOrderByDisplayOrderAsc();
}
