package com.ma.backend.modules.wishlist.repository;

import com.ma.backend.modules.wishlist.entity.WishlistItem;
import com.ma.backend.modules.wishlist.entity.WishlistItemId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface WishlistRepository extends JpaRepository<WishlistItem, WishlistItemId> {

    @Query(
            value = """
                    SELECT w FROM WishlistItem w
                    JOIN FETCH w.product p
                    WHERE w.id.userId = :userId
                      AND p.isActive = true
                      AND p.deletedAt IS NULL
                    """,
            countQuery = """
                    SELECT COUNT(w) FROM WishlistItem w
                    JOIN w.product p
                    WHERE w.id.userId = :userId
                      AND p.isActive = true
                      AND p.deletedAt IS NULL
                    """
    )
    Page<WishlistItem> findActiveByUserId(@Param("userId") UUID userId, Pageable pageable);

    boolean existsByIdUserIdAndIdProductId(UUID userId, Integer productId);

    Optional<WishlistItem> findByIdUserIdAndIdProductId(UUID userId, Integer productId);

    @Query("""
            SELECT COUNT(w) FROM WishlistItem w
            JOIN w.product p
            WHERE w.id.userId = :userId
              AND p.isActive = true
              AND p.deletedAt IS NULL
            """)
    long countActiveByUserId(@Param("userId") UUID userId);

    void deleteByIdUserIdAndIdProductId(UUID userId, Integer productId);

    void deleteByIdUserId(UUID userId);
}
