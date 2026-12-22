package com.ma.backend.modules.recommendation.entity;

import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "user_product_views")
@Getter
@Setter
@NoArgsConstructor
public class UserProductView {

    @EmbeddedId
    private UserProductViewId id;

    @MapsId("userId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @MapsId("productId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "view_count", nullable = false)
    private Integer viewCount = 1;

    @Column(name = "last_viewed_at", nullable = false)
    private Instant lastViewedAt;

    @PrePersist
    protected void onCreate() {
        if (viewCount == null || viewCount < 1) {
            viewCount = 1;
        }
        if (lastViewedAt == null) {
            lastViewedAt = Instant.now();
        }
    }
}
