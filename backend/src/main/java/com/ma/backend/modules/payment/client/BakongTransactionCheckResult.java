package com.ma.backend.modules.payment.client;

import java.math.BigDecimal;

public record BakongTransactionCheckResult(
        Outcome outcome,
        Integer responseCode,
        String responseMessage,
        String transactionHash,
        String fromAccountId,
        String toAccountId,
        String currency,
        BigDecimal amount,
        String externalRef,
        Long createdDateMs,
        Long acknowledgedDateMs
) {
    public enum Outcome {
        PAID,
        NOT_FOUND,
        FAILED
    }
}
