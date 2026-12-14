package com.ma.backend.modules.payment.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentStatusHistoryResponse {
    private UUID id;
    private String fromStatus;
    private String toStatus;
    private String source;
    private String note;
    private Instant changedAt;
}
