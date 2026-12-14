package com.ma.backend.modules.payment.dto.request;

import com.ma.backend.modules.payment.enums.PaymentStatus;
import lombok.Data;

import java.time.Instant;
import java.util.UUID;

@Data
public class AdminPaymentFilterRequest {
    private PaymentStatus status;
    private UUID orderId;
    private String orderNumber;
    private String currency;
    private Instant createdFrom;
    private Instant createdTo;
}
