
package com.ma.backend.modules.catalog.repository;

import com.ma.backend.modules.catalog.entity.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface ProductRepository
        extends JpaRepository<Product, Integer>,
        JpaSpecificationExecutor<Product> {

    @EntityGraph(attributePaths = {"subcategory", "images", "variants"})
    @Query("""
    SELECT p FROM Product p
    WHERE p.uuidId = :uuidId
    AND p.deletedAt IS NULL
    AND p.isActive = :isActive
    """)
    Optional<Product> findProductDetail(UUID uuidId, boolean isActive);

    Page<Product> findByDeletedAtIsNotNull(Pageable pageable);

    boolean existsBySubcategoryId(UUID subcategoryId);
}
