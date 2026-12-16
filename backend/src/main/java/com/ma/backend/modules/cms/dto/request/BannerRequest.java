package com.ma.backend.modules.cms.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BannerRequest {

    @NotBlank(message = "Banner title is required")
    @Size(max = 255, message = "Banner title must not exceed 255 characters")
    private String title;

    @Size(max = 1000, message = "Banner subtitle must not exceed 1000 characters")
    private String subtitle;

    @NotBlank(message = "Banner image URL is required")
    @Pattern(regexp = "^https?://.+", message = "Banner image URL must start with http:// or https://")
    private String imageUrl;

    @Size(max = 30, message = "Link type must not exceed 30 characters")
    private String linkType;

    @Size(max = 255, message = "Link target must not exceed 255 characters")
    private String linkTarget;

    @Min(value = 0, message = "Display order must be zero or positive")
    private Integer displayOrder;

    private Boolean isActive;

    private Instant startsAt;

    private Instant expiresAt;
}
