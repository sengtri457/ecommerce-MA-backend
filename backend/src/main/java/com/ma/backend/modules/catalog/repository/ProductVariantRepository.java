package com.ma.backend.modules.catalog.repository;

import com.ma.backend.modules.catalog.entity.ProductVariant;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductVariantRepository extends
        JpaRepository<ProductVariant, UUID>,
        JpaSpecificationExecutor<ProductVariant> {

    Optional<ProductVariant> findBySku(String sku);

    List<ProductVariant> findByProductIdAndIsActiveTrueAndDeletedAtIsNull(
            Integer productId
    );

    List<ProductVariant> findByProductIdInAndIsActiveTrueAndDeletedAtIsNullOrderByProductIdAscCreatedAtAsc(
            Collection<Integer> productIds
    );

    Optional<ProductVariant> findByIdAndDeletedAtIsNull(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pv FROM ProductVariant pv WHERE pv.id = :id AND pv.deletedAt IS NULL")
    Optional<ProductVariant> findByIdForUpdate(@Param("id") UUID id);

    boolean existsBySku(String sku);

    boolean existsByProductIdAndColorNameAndSize(
            Integer productId,
            String colorName,
            String size
    );

    boolean existsBySkuAndIdNot(String sku, UUID id);

    boolean existsByProductIdAndColorNameAndSizeAndIdNot(
            Integer productId,
            String colorName,
            String size,
            UUID id
    );

    @Query("""
            SELECT DISTINCT pv.size
            FROM ProductVariant pv
            WHERE pv.isActive = true
              AND pv.deletedAt IS NULL
              AND pv.product.isActive = true
              AND pv.product.deletedAt IS NULL
            ORDER BY pv.size ASC
            """)
    List<String> findAllAvailableSizes();

    @Query("""
            SELECT DISTINCT pv.colorName
            FROM ProductVariant pv
            WHERE pv.isActive = true
              AND pv.deletedAt IS NULL
              AND pv.product.isActive = true
              AND pv.product.deletedAt IS NULL
            ORDER BY pv.colorName ASC
            """)
    List<String> findAllAvailableColors();

    @Query("""
            SELECT COUNT(pv)
            FROM ProductVariant pv
            WHERE pv.isActive = true
              AND pv.deletedAt IS NULL
              AND pv.product.isActive = true
              AND pv.product.deletedAt IS NULL
              AND pv.stockQuantity <= :threshold
            """)
    long countLowStockActiveVariants(@Param("threshold") int threshold);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
    DELETE FROM ProductVariant v
    WHERE v.deletedAt IS NOT NULL
""")
    int deleteAllDeletedVariants();
}
