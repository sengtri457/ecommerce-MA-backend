package com.ma.backend.modules.payment.client;

import com.ma.backend.common.exception.PaymentProviderException;
import com.ma.backend.modules.payment.config.BakongProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class HttpBakongApiClient implements BakongApiClient {

    private static final long DEFAULT_CLIENT_RETRY_AFTER_SECONDS = 5L;
    private static final long MAX_CLIENT_RETRY_AFTER_SECONDS = 30L;
    private static final long MAX_RETRY_SLEEP_MS = 2000L;
    private static final int MAX_SAFE_MESSAGE_LEN = 160;
    private static final long DEEP_LINK_TIMEOUT_MS = 3000L;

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

        String trimmedToken = token.trim();
        int maxRetries = Math.max(properties.getApi().getMaxRetries(), 0);
        long baseBackoffMs = Math.max(properties.getApi().getRetryBackoffMs(), 0L);

        String rawBody = null;
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                rawBody = bakongRestClient.post()
                        .uri("/v1/check_transaction_by_md5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .headers(headers -> headers.setBearerAuth(trimmedToken))
                        .body(Map.of("md5", md5.trim()))
                        .retrieve()
                        .body(String.class);
                break;
            } catch (RestClientResponseException ex) {
                int status = ex.getStatusCode().value();
                Long headerRetryAfter = parseRetryAfterSeconds(ex.getResponseHeaders());
                boolean retryable = isRetryableStatus(status);
                if (retryable && attempt < maxRetries) {
                    long delayMs = computeRetrySleepMs(attempt + 1, baseBackoffMs, headerRetryAfter);
                    log.warn("Bakong API returned transient HTTP {} (attempt {}/{}); retrying in {}ms",
                            status, attempt + 1, maxRetries + 1, delayMs);
                    sleepBeforeRetry(delayMs);
                    continue;
                }
                Long clientRetryAfter = retryable
                        ? (headerRetryAfter != null ? headerRetryAfter : DEFAULT_CLIENT_RETRY_AFTER_SECONDS)
                        : null;
                throw new PaymentProviderException(
                        buildHttpErrorMessage(status, ex.getResponseBodyAsString(), trimmedToken),
                        status,
                        clientRetryAfter,
                        ex
                );
            } catch (RestClientException ex) {
                throw new PaymentProviderException(
                        "Failed to reach Bakong API.",
                        null,
                        DEFAULT_CLIENT_RETRY_AFTER_SECONDS,
                        ex
                );
            }
        }

        if (!StringUtils.hasText(rawBody)) {
            throw new PaymentProviderException("Empty response received from Bakong API.");
        }

        return parseResponse(rawBody, trimmedToken);
    }

    @Override
    public String createDeepLink(String qrPayload) {
        // The shopper is waiting for the QR, so give up long before the normal timeout.
        return CompletableFuture.supplyAsync(() -> requestDeepLink(qrPayload), Thread::startVirtualThread)
                .completeOnTimeout(null, DEEP_LINK_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .exceptionally(ex -> {
                    log.warn("Bakong did not create an app link: {}", ex.getMessage());
                    return null;
                })
                .join();
    }

    private String requestDeepLink(String qrPayload) {
        String body = bakongRestClient.post()
                .uri("/v1/generate_deeplink_by_qr")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(Map.of("qr", qrPayload))
                .retrieve()
                .body(String.class);
        if (!StringUtils.hasText(body)) {
            return null;
        }
        String link = extractText(objectMapper.readTree(body).path("data").path("shortLink"));
        return link != null && link.startsWith("https://") ? link : null;
    }

    private BakongTransactionCheckResult parseResponse(String rawBody, String secretToken) {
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

        Integer errorCode = parseInt(root.path("errorCode"));
        String responseMessage = sanitizeProviderMessage(extractResponseMessage(root), secretToken);

        if (responseCode == 1) {
            if (errorCode == null || errorCode == 1) {
                return new BakongTransactionCheckResult(
                        BakongTransactionCheckResult.Outcome.NOT_FOUND,
                        responseCode,
                        responseMessage,
                        null, null, null, null, null, null, null, null
                );
            }
            if (errorCode == 3) {
                return new BakongTransactionCheckResult(
                        BakongTransactionCheckResult.Outcome.FAILED,
                        responseCode,
                        responseMessage,
                        null, null, null, null, null, null, null, null
                );
            }
            Long retryAfter = (errorCode == 9 || errorCode == 17 || errorCode == 20)
                    ? DEFAULT_CLIENT_RETRY_AFTER_SECONDS
                    : null;
            throw new PaymentProviderException(
                    buildRejectedMessage("errorCode", errorCode, responseMessage),
                    null,
                    retryAfter,
                    null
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
            throw new PaymentProviderException(buildRejectedMessage("code", responseCode, responseMessage));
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

    private boolean isRetryableStatus(int status) {
        return status == 429 || status == 502 || status == 503 || status == 504;
    }

    private Long parseRetryAfterSeconds(HttpHeaders headers) {
        if (headers == null) {
            return null;
        }
        String raw = headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            long seconds = Long.parseLong(raw.trim());
            if (seconds <= 0) {
                return null;
            }
            return Math.min(seconds, MAX_CLIENT_RETRY_AFTER_SECONDS);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private long computeRetrySleepMs(int nextAttempt, long baseBackoffMs, Long headerRetryAfterSeconds) {
        if (baseBackoffMs <= 0) {
            return 0L;
        }
        long backoff = baseBackoffMs * nextAttempt;
        long desired = headerRetryAfterSeconds != null
                ? Math.max(backoff, headerRetryAfterSeconds * 1000L)
                : backoff;
        return Math.min(desired, MAX_RETRY_SLEEP_MS);
    }

    private void sleepBeforeRetry(long delayMs) {
        if (delayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new PaymentProviderException(
                    "Bakong API retry interrupted.",
                    null,
                    DEFAULT_CLIENT_RETRY_AFTER_SECONDS,
                    ex
            );
        }
    }

    private String buildHttpErrorMessage(int status, String responseBody, String secretToken) {
        Integer errorCode = null;
        String message = null;
        if (StringUtils.hasText(responseBody)) {
            try {
                JsonNode root = objectMapper.readTree(responseBody);
                if (root != null && root.isObject()) {
                    errorCode = parseIntLenient(root.path("errorCode"));
                    message = sanitizeProviderMessage(extractResponseMessage(root), secretToken);
                }
            } catch (JacksonException ignored) {
                // Non-JSON upstream error body (e.g., proxy HTML page).
            }
        }
        if (errorCode != null && message != null) {
            return "Bakong API returned HTTP status " + status
                    + " (errorCode=" + errorCode + ", message=\"" + message + "\").";
        }
        if (errorCode != null) {
            return "Bakong API returned HTTP status " + status + " (errorCode=" + errorCode + ").";
        }
        if (message != null) {
            return "Bakong API returned HTTP status " + status + " (message=\"" + message + "\").";
        }
        return "Bakong API returned HTTP status " + status + ".";
    }

    private String buildRejectedMessage(String codeLabel, int codeValue, String message) {
        if (message != null) {
            return "Bakong verification rejected with " + codeLabel + " " + codeValue
                    + " (message=\"" + message + "\").";
        }
        return "Bakong verification rejected with " + codeLabel + " " + codeValue + ".";
    }

    private String extractResponseMessage(JsonNode root) {
        String responseMessage = extractText(root.path("responseMessage"));
        if (responseMessage != null) {
            return responseMessage;
        }
        return extractText(root.path("status").path("message"));
    }

    private String sanitizeProviderMessage(String message, String secretToken) {
        if (!StringUtils.hasText(message)) {
            return null;
        }
        String normalized = message.replaceAll("[\\r\\n\\t]+", " ")
                .replaceAll("\\s{2,}", " ")
                .trim();
        if (normalized.isEmpty()) {
            return null;
        }
        if (StringUtils.hasText(secretToken) && normalized.contains(secretToken)) {
            normalized = normalized.replace(secretToken, "[REDACTED]");
        }
        if (normalized.length() > MAX_SAFE_MESSAGE_LEN) {
            normalized = normalized.substring(0, MAX_SAFE_MESSAGE_LEN);
        }
        return normalized;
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
        if (node.isIntegralNumber()) {
            return node.asInt();
        }
        if (node.isNumber()) {
            return node.decimalValue().intValue();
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

    private Integer parseIntLenient(JsonNode node) {
        try {
            return parseInt(node);
        } catch (PaymentProviderException ignored) {
            return null;
        }
    }

    private Long parseLong(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.decimalValue().longValue();
        }
        if (node.isString()) {
            String text = node.asString("").trim();
            if (text.isEmpty()) {
                return null;
            }
            try {
                return new BigDecimal(text).longValue();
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
