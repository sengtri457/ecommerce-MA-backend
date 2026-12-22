package com.ma.backend.modules.catalog.repository;

import com.ma.backend.modules.catalog.entity.ProductImage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ProductImageRepository extends JpaRepository<ProductImage, UUID> {

    List<ProductImage> findByProductIdOrderByDisplayOrderAsc(Integer productId);

    List<ProductImage> findByProductIdInOrderByProductIdAscDisplayOrderAsc(Collection<Integer> productIds);
}
