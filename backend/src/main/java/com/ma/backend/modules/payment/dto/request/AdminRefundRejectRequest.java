package com.ma.backend.modules.payment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class AdminRefundRejectRequest {

    @NotBlank(message = "Rejection note is required")
    @Size(max = 1000, message = "Rejection note must not exceed 1000 characters")
    private String note;
}
