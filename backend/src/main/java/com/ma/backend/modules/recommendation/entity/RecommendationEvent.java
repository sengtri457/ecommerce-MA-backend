package com.ma.backend.modules.recommendation.entity;

import com.ma.backend.modules.recommendation.enums.RecommendationEventType;
import com.ma.backend.modules.recommendation.enums.RecommendationStrategy;
import com.ma.backend.modules.recommendation.enums.RecommendationSurface;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "recommendation_events")
@Getter
@Setter
@NoArgsConstructor
public class RecommendationEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "session_key", length = 64)
    private String sessionKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "surface", nullable = false, length = 32)
    private RecommendationSurface surface;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 32)
    private RecommendationEventType eventType;

    @Column(name = "product_id", nullable = false)
    private Integer productId;

    @Column(name = "source_product_id")
    private Integer sourceProductId;

    @Enumerated(EnumType.STRING)
    @Column(name = "strategy", nullable = false, length = 32)
    private RecommendationStrategy strategy;

    @Column(name = "position")
    private Short position;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
