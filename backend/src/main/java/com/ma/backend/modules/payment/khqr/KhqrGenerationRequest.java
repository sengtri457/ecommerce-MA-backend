package com.ma.backend.modules.payment.khqr;

import java.math.BigDecimal;
import java.time.Instant;

public record KhqrGenerationRequest(
        String merchantAccountId,
        String accountType,
        String merchantId,
        String acquiringBank,
        String merchantName,
        String merchantCity,
        String billNumber,
        BigDecimal amount,
        String currency,
        Instant createdAt,
        Instant expiresAt,
        String deepLinkBaseUrl
) {}
