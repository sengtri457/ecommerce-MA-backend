package com.ma.backend.modules.catalog.repository;

import com.ma.backend.modules.catalog.entity.Subcategory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubcategoryRepository extends JpaRepository<Subcategory, UUID> {

    Optional<Subcategory> findByCategoryIdAndSlug(UUID categoryId, String slug);

    List<Subcategory> findByCategoryId(UUID categoryId);
}
