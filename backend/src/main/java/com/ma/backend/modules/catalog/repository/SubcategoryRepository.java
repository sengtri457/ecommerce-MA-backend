package com.ma.backend.modules.catalog.repository;

import com.ma.backend.modules.catalog.entity.Subcategory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SubcategoryRepository extends JpaRepository<Subcategory, UUID> {

    List<Subcategory> findByCategoryId(UUID categoryId);

    boolean existsByCategoryId(UUID categoryId);

    boolean existsByCategoryIdAndSlug(UUID categoryId, String slug);

    boolean existsByCategoryIdAndSlugAndIdNot(UUID categoryId, String slug, UUID id);
}
