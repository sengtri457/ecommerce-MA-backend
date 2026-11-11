package com.ma.backend.modules.catalog.repository;

import com.ma.backend.modules.catalog.entity.ProductVariant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, UUID> {

    Optional<ProductVariant> findBySku(String sku);

    List<ProductVariant> findByProductIdAndIsActiveTrueAndDeletedAtIsNull(
            Integer productId
    );
}
