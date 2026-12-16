package com.ma.backend.modules.cms.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BannerResponse {
    private UUID id;
    private String title;
    private String subtitle;
    private String imageUrl;
    private String linkType;
    private String linkTarget;
    private Integer displayOrder;
    private boolean isActive;
    private Instant startsAt;
    private Instant expiresAt;
}
