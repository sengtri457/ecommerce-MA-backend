package com.ma.backend.modules.review.repository;

import com.ma.backend.modules.review.entity.ProductReview;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductReviewRepository extends JpaRepository<ProductReview, UUID>, JpaSpecificationExecutor<ProductReview> {

    Page<ProductReview> findByProductId(Integer productId, Pageable pageable);

    Optional<ProductReview> findByIdAndProductId(UUID id, Integer productId);

    Optional<ProductReview> findByProductIdAndUserId(Integer productId, UUID userId);

    boolean existsByProductIdAndUserId(Integer productId, UUID userId);

    long countByProductId(Integer productId);

    @Query("SELECT AVG(r.rating) FROM ProductReview r WHERE r.product.id = :productId")
    Double findAverageRatingByProductId(@Param("productId") Integer productId);

    @Query("SELECT r.rating, COUNT(r) FROM ProductReview r WHERE r.product.id = :productId GROUP BY r.rating")
    List<Object[]> countGroupedByRatingForProduct(@Param("productId") Integer productId);
}
