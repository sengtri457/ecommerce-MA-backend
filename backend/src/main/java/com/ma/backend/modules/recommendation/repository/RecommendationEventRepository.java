package com.ma.backend.modules.recommendation.repository;

import com.ma.backend.modules.recommendation.entity.RecommendationEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface RecommendationEventRepository extends JpaRepository<RecommendationEvent, UUID> {
}
