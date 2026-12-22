
package com.ma.backend.modules.catalog.repository;

import com.ma.backend.modules.catalog.entity.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductRepository
        extends JpaRepository<Product, Integer>,
        JpaSpecificationExecutor<Product> {

    @Query("""
    SELECT p FROM Product p
    WHERE p.id = :id
    AND p.deletedAt IS NULL
    """)
    Optional<Product> findProductDetail(Integer id);

    @Query("""
            SELECT p FROM Product p
            JOIN FETCH p.subcategory
            WHERE p.id IN :ids
              AND p.isActive = true
              AND p.deletedAt IS NULL
            """)
    List<Product> findActiveWithSubcategoryByIdIn(@Param("ids") Collection<Integer> ids);

    Page<Product> findByDeletedAtIsNotNull(Pageable pageable);

    boolean existsBySubcategoryId(UUID subcategoryId);

    @Query(value = """
        SELECT p.*
        FROM products p
        JOIN order_items oi ON oi.product_id = p.id
        JOIN orders o ON o.id = oi.order_id
        WHERE o.status IN (
            'PAID',
            'PROCESSING',
            'READY_FOR_PICKUP',
            'DISPATCHED',
            'OUT_FOR_DELIVERY',
            'DELIVERED'
        )
        AND p.is_active = true
        AND p.deleted_at IS NULL
        GROUP BY p.id
        ORDER BY SUM(oi.quantity) DESC, p.created_at DESC
        LIMIT :limit
        """, nativeQuery = true)
    List<Product> findBestSellingProducts(@Param("limit") int limit);
}
