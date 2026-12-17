package com.ma.backend.modules.cart.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CartResponse {
    private List<CartItemResponse> items;
    private int totalLineItems;
    private int totalQuantity;
    private int selectedQuantity;
    private BigDecimal estimatedSubtotal;
    private BigDecimal estimatedShippingFee;
    private BigDecimal freeShippingThreshold;
    private BigDecimal estimatedTotal;
    private String currency;
    private String pricingNote;
}
