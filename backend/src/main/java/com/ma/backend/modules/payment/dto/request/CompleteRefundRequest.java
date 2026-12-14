package com.ma.backend.modules.payment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CompleteRefundRequest {

    @NotBlank(message = "Payout reference is required")
    @Size(max = 128, message = "Payout reference must not exceed 128 characters")
    private String payoutReference;

    private Boolean restockInventory;

    @Size(max = 1000, message = "Note must not exceed 1000 characters")
    private String note;
}
