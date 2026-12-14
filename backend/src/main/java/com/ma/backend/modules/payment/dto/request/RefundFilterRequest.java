package com.ma.backend.modules.payment.dto.request;

import com.ma.backend.modules.payment.enums.RefundStatus;
import lombok.Data;

import java.util.UUID;

@Data
public class RefundFilterRequest {
    private RefundStatus status;
    private UUID orderId;
    private UUID customerId;
    private String orderNumber;
}
