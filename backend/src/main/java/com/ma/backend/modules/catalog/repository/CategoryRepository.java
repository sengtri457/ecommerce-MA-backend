package com.ma.backend.modules.catalog.repository;

import com.ma.backend.modules.catalog.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    Optional<Category> findBySlug(String slug);

    List<Category> findByDepartmentIdOrderByDisplayOrderAsc(UUID departmentId);

    boolean existsByDepartmentId(UUID departmentId);
}
