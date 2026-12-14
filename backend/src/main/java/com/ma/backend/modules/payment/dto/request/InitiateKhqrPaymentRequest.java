package com.ma.backend.modules.payment.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.UUID;

@Data
public class InitiateKhqrPaymentRequest {

    @NotNull(message = "Order ID is required")
    private UUID orderId;

    @Size(max = 3, message = "Currency must be a 3-letter ISO code")
    private String currency;
}
