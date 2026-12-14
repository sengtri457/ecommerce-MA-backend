package com.ma.backend.modules.payment.client;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class PaymentMetadataRedactor {

    private final ObjectMapper objectMapper;

    public String toRedactedJson(BakongTransactionCheckResult result) {
        if (result == null) {
            return null;
        }
        Map<String, Object> safe = new LinkedHashMap<>();
        safe.put("outcome", result.outcome() != null ? result.outcome().name() : null);
        safe.put("responseCode", result.responseCode());
        safe.put("responseMessage", result.responseMessage());
        safe.put("transactionHash", result.transactionHash());
        safe.put("fromAccountId", maskAccountId(result.fromAccountId()));
        safe.put("toAccountId", result.toAccountId());
        safe.put("currency", result.currency());
        safe.put("amount", result.amount() != null ? result.amount().toPlainString() : null);
        safe.put("externalRef", result.externalRef());
        safe.put("createdDateMs", result.createdDateMs());
        safe.put("acknowledgedDateMs", result.acknowledgedDateMs());
        return objectMapper.writeValueAsString(safe);
    }

    public String maskAccountId(String accountId) {
        if (!StringUtils.hasText(accountId)) {
            return null;
        }
        String trimmed = accountId.trim();
        int atIndex = trimmed.indexOf('@');
        if (atIndex <= 0) {
            return trimmed.length() <= 2 ? "***" : trimmed.substring(0, 2) + "***";
        }
        String local = trimmed.substring(0, atIndex);
        String domain = trimmed.substring(atIndex);
        String prefix = local.length() <= 2 ? "" : local.substring(0, 2);
        return prefix + "***" + domain;
    }
}
