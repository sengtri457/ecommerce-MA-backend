package com.ma.backend.modules.order.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.UUID;

@Data
public class PlaceOrderRequest {

    @NotNull(message = "Shipping address ID is required")
    private UUID shippingAddressId;

    @Size(max = 100, message = "Idempotency key must not exceed 100 characters")
    private String idempotencyKey;

    @Size(max = 50, message = "Promo code must not exceed 50 characters")
    private String promoCode;

    @Size(max = 500, message = "Notes must not exceed 500 characters")
    private String notes;

    @Size(max = 50, message = "Payment method must not exceed 50 characters")
    private String paymentMethod;
}
