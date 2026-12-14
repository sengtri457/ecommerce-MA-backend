package com.ma.backend.modules.payment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateRefundRequest {

    @NotBlank(message = "Refund reason is required")
    @Size(max = 1000, message = "Refund reason must not exceed 1000 characters")
    private String reason;

    @Size(max = 120, message = "Customer refund account must not exceed 120 characters")
    private String customerRefundAccount;

    @Size(max = 100, message = "Idempotency key must not exceed 100 characters")
    private String idempotencyKey;
}
