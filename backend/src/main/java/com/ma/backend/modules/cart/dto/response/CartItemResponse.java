package com.ma.backend.modules.cart.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CartItemResponse {
    private UUID id;
    private UUID variantId;
    private Integer productId;
    private UUID productUuid;
    private String sku;
    private String title;
    private String brand;
    private String colorName;
    private String colorHex;
    private String size;
    private String imageUrl;
    private BigDecimal displayUnitPrice;
    private BigDecimal originalPrice;
    private BigDecimal lineTotal;
    private int quantity;
    private int availableStock;
    private boolean available;
    private boolean selected;
    private Instant createdAt;
    private Instant updatedAt;
}
