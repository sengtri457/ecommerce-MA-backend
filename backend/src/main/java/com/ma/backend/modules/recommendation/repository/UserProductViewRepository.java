package com.ma.backend.modules.recommendation.repository;

import com.ma.backend.modules.recommendation.entity.UserProductView;
import com.ma.backend.modules.recommendation.entity.UserProductViewId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface UserProductViewRepository extends JpaRepository<UserProductView, UserProductViewId> {

    long countByIdUserId(UUID userId);

    void deleteByIdUserId(UUID userId);
}
