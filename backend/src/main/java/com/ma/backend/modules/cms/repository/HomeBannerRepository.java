package com.ma.backend.modules.cms.repository;

import com.ma.backend.modules.cms.entity.HomeBanner;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface HomeBannerRepository extends JpaRepository<HomeBanner, UUID> {

    List<HomeBanner> findAllByOrderByDisplayOrderAscIdAsc();

    @Query("""
            SELECT b FROM HomeBanner b
            WHERE b.isActive = true
              AND (b.startsAt IS NULL OR b.startsAt <= :now)
              AND (b.expiresAt IS NULL OR b.expiresAt > :now)
            ORDER BY b.displayOrder ASC, b.id ASC
            """)
    List<HomeBanner> findActiveVisibleBanners(@Param("now") Instant now);
}
