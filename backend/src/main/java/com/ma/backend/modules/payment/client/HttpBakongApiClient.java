package com.ma.backend.modules.payment.client;

import com.ma.backend.common.exception.PaymentProviderException;
import com.ma.backend.modules.payment.config.BakongProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.Map;

@Component
public class HttpBakongApiClient implements BakongApiClient {

    private final RestClient bakongRestClient;
    private final BakongProperties properties;
    private final ObjectMapper objectMapper;

    public HttpBakongApiClient(
            @Qualifier("bakongRestClient") RestClient bakongRestClient,
            BakongProperties properties,
            ObjectMapper objectMapper
    ) {
        this.bakongRestClient = bakongRestClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public BakongTransactionCheckResult checkTransactionByMd5(String md5) {
        if (!StringUtils.hasText(md5)) {
            throw new PaymentProviderException("KHQR MD5 hash is required for Bakong verification.");
        }
        String token = properties.getApi().getToken();
        if (!StringUtils.hasText(token)) {
            throw new PaymentProviderException("Bakong API token is not configured.");
        }

        String rawBody;
        try {
            rawBody = bakongRestClient.post()
                    .uri("/v1/check_transaction_by_md5")
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(headers -> headers.setBearerAuth(token.trim()))
                    .body(Map.of("md5", md5.trim()))
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException ex) {
            throw new PaymentProviderException(
                    "Bakong API returned HTTP status " + ex.getStatusCode().value() + ".",
                    ex
            );
        } catch (RestClientException ex) {
            throw new PaymentProviderException("Failed to reach Bakong API.", ex);
        }

        if (!StringUtils.hasText(rawBody)) {
            throw new PaymentProviderException("Empty response received from Bakong API.");
        }

        return parseResponse(rawBody);
    }

    private BakongTransactionCheckResult parseResponse(String rawBody) {
        JsonNode root;
        try {
            root = objectMapper.readTree(rawBody);
        } catch (JacksonException ex) {
            throw new PaymentProviderException("Malformed JSON received from Bakong API.", ex);
        }

        if (root == null || !root.isObject()) {
            throw new PaymentProviderException("Malformed JSON object received from Bakong API.");
        }

        Integer responseCode = extractResponseCode(root);
        if (responseCode == null) {
            throw new PaymentProviderException("Bakong API response is missing responseCode.");
        }

        String responseMessage = extractText(root.path("responseMessage"));
        if (responseMessage == null) {
            responseMessage = extractText(root.path("status").path("message"));
        }

        if (responseCode == 1) {
            return new BakongTransactionCheckResult(
                    BakongTransactionCheckResult.Outcome.NOT_FOUND,
                    responseCode,
                    responseMessage,
                    null, null, null, null, null, null, null, null
            );
        }
        if (responseCode == 3) {
            return new BakongTransactionCheckResult(
                    BakongTransactionCheckResult.Outcome.FAILED,
                    responseCode,
                    responseMessage,
                    null, null, null, null, null, null, null, null
            );
        }
        if (responseCode != 0) {
            throw new PaymentProviderException("Bakong verification rejected with code " + responseCode + ".");
        }

        JsonNode data = root.path("data");
        if (!data.isObject()) {
            throw new PaymentProviderException("Malformed Bakong response payload: missing data object.");
        }

        BigDecimal amount = parseAmount(data.path("amount"));
        if (amount == null) {
            throw new PaymentProviderException("Malformed Bakong response payload: invalid amount.");
        }

        return new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.PAID,
                responseCode,
                responseMessage,
                extractText(data.path("hash")),
                extractText(data.path("fromAccountId")),
                extractText(data.path("toAccountId")),
                extractText(data.path("currency")),
                amount,
                extractText(data.path("externalRef")),
                parseLong(data.path("createdDateMs")),
                parseLong(data.path("acknowledgedDateMs"))
        );
    }

    private Integer extractResponseCode(JsonNode root) {
        JsonNode topLevel = root.path("responseCode");
        Integer parsed = parseInt(topLevel);
        if (parsed != null) {
            return parsed;
        }
        // Fallback for nested status.code envelope seen in some Bakong Open API docs.
        return parseInt(root.path("status").path("code"));
    }

    private Integer parseInt(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.asInt();
        }
        if (node.isString()) {
            String text = node.asString("").trim();
            if (text.isEmpty()) {
                return null;
            }
            try {
                return Integer.parseInt(text);
            } catch (NumberFormatException ex) {
                throw new PaymentProviderException("Malformed integer in Bakong response.", ex);
            }
        }
        return null;
    }

    private Long parseLong(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.asLong();
        }
        if (node.isString()) {
            String text = node.asString("").trim();
            if (text.isEmpty()) {
                return null;
            }
            try {
                return Long.parseLong(text);
            } catch (NumberFormatException ex) {
                throw new PaymentProviderException("Malformed timestamp in Bakong response.", ex);
            }
        }
        return null;
    }

    private BigDecimal parseAmount(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        if (node.isString()) {
            String text = node.asString("").trim();
            if (text.isEmpty()) {
                return null;
            }
            try {
                return new BigDecimal(text);
            } catch (NumberFormatException ex) {
                throw new PaymentProviderException("Malformed Bakong response payload: invalid amount.", ex);
            }
        }
        return null;
    }

    private String extractText(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (node.isString() || node.isNumber() || node.isBoolean()) {
            String text = node.asString("");
            return StringUtils.hasText(text) ? text.trim() : null;
        }
        return null;
    }
}
