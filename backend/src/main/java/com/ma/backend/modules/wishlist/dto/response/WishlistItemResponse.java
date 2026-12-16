package com.ma.backend.modules.wishlist.dto.response;

import com.ma.backend.modules.catalog.dto.response.ProductVariantResponse;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WishlistItemResponse {
    private Integer productId;
    private UUID productUuid;
    private String title;
    private String brand;
    private BigDecimal basePrice;
    private BigDecimal originalPrice;
    private Integer discountPercent;
    private BigDecimal rating;
    private Integer reviewCount;
    private String primaryImageUrl;
    private boolean inStock;
    private List<ProductVariantResponse> variants;
    private Instant addedAt;
}
