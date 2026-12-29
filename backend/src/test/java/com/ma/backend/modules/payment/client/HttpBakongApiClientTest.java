package com.ma.backend.modules.payment.client;

import com.ma.backend.common.exception.PaymentProviderException;
import com.ma.backend.modules.payment.config.BakongProperties;
import com.ma.backend.modules.payment.config.PaymentConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class HttpBakongApiClientTest {

    private static final String SECRET_TOKEN = "secret-bakong-bearer-token-value";

    private BakongProperties properties;
    private MockRestServiceServer mockServer;
    private HttpBakongApiClient client;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        properties = new BakongProperties();
        properties.getApi().setBaseUrl("https://api-bakong.nbc.gov.kh");
        properties.getApi().setToken(SECRET_TOKEN);
        properties.getApi().setMaxRetries(0);
        properties.getApi().setRetryBackoffMs(0);

        RestClient.Builder builder = RestClient.builder()
                .baseUrl(properties.getApi().getBaseUrl());
        mockServer = MockRestServiceServer.bindTo(builder).build();
        client = new HttpBakongApiClient(builder.build(), properties, objectMapper);
    }

    @Test
    void parsesPaidTransactionResponseFromCheckByMd5() {
        String responseJson = """
                {
                  "responseCode": 0,
                  "responseMessage": "Success",
                  "data": {
                    "hash": "9B3D5E11AA",
                    "fromAccountId": "dara.sok@aclb",
                    "toAccountId": "ma_atelier@bkrt",
                    "currency": "USD",
                    "amount": "102.50",
                    "externalRef": "MA-ORD-0001",
                    "createdDateMs": 1718000000000,
                    "acknowledgedDateMs": 1718000002000
                  }
                }
                """;

        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + SECRET_TOKEN))
                .andExpect(content().json("{\"md5\":\"abc123md5\"}"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        BakongTransactionCheckResult result = client.checkTransactionByMd5("abc123md5");

        assertEquals(BakongTransactionCheckResult.Outcome.PAID, result.outcome());
        assertEquals(0, result.responseCode());
        assertEquals("9B3D5E11AA", result.transactionHash());
        assertEquals("dara.sok@aclb", result.fromAccountId());
        assertEquals("ma_atelier@bkrt", result.toAccountId());
        assertEquals("USD", result.currency());
        assertEquals(new BigDecimal("102.50"), result.amount());
        assertEquals("MA-ORD-0001", result.externalRef());
        mockServer.verify();
    }

    @Test
    void appLinkComesFromBakongAndAnyFailureGivesNone() {
        String url = "https://api-bakong.nbc.gov.kh/v1/generate_deeplink_by_qr";
        mockServer.expect(requestTo(url))
                .andExpect(content().json("{\"qr\":\"000201\"}"))
                .andRespond(withSuccess(
                        "{\"responseCode\":0,\"data\":{\"shortLink\":\"https://bakong.page.link/abc\"}}",
                        MediaType.APPLICATION_JSON
                ));
        mockServer.expect(requestTo(url)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        mockServer.expect(requestTo(url))
                .andRespond(withSuccess("{\"responseCode\":1,\"data\":null}", MediaType.APPLICATION_JSON));

        assertEquals("https://bakong.page.link/abc", client.createDeepLink("000201"));
        assertNull(client.createDeepLink("000201"));
        assertNull(client.createDeepLink("000201"));
        mockServer.verify();
    }

    @Test
    void mapsNotFoundAndFailedOutcomesCleanly() {
        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withSuccess("{\"responseCode\":1,\"responseMessage\":\"Transaction could not be found.\"}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withSuccess("{\"responseCode\":3,\"responseMessage\":\"Transaction failed.\"}", MediaType.APPLICATION_JSON));

        assertEquals(BakongTransactionCheckResult.Outcome.NOT_FOUND, client.checkTransactionByMd5("md5-1").outcome());
        assertEquals(BakongTransactionCheckResult.Outcome.FAILED, client.checkTransactionByMd5("md5-2").outcome());
        mockServer.verify();
    }

    @Test
    void throwsProviderExceptionWithoutLeakingTokenOnErrorsTimeoutsAndMalformedJson() {
        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withSuccess("{\"responseCode\":6,\"responseMessage\":\"Unauthorized\"}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("gateway error"));
        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withSuccess("{not-valid-json", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withSuccess("{\"responseCode\":0,\"data\":{\"hash\":\"h1\",\"amount\":\"abc\"}}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withException(new SocketTimeoutException("Read timed out")));

        PaymentProviderException code6Ex = assertThrows(PaymentProviderException.class,
                () -> client.checkTransactionByMd5("md5-u"));
        assertFalse(code6Ex.getMessage().contains(SECRET_TOKEN));

        PaymentProviderException httpEx = assertThrows(PaymentProviderException.class,
                () -> client.checkTransactionByMd5("md5-500"));
        assertFalse(httpEx.getMessage().contains(SECRET_TOKEN));

        assertThrows(PaymentProviderException.class, () -> client.checkTransactionByMd5("md5-bad-json"));
        assertThrows(PaymentProviderException.class, () -> client.checkTransactionByMd5("md5-bad-amt"));
        assertThrows(PaymentProviderException.class, () -> client.checkTransactionByMd5("md5-timeout"));

        properties.getApi().setToken("");
        assertThrows(PaymentProviderException.class, () -> client.checkTransactionByMd5("md5-notoken"));
        mockServer.verify();
    }

    @Test
    void redactorMasksSenderAccountWithoutExposingSecrets() {
        PaymentMetadataRedactor redactor = new PaymentMetadataRedactor(objectMapper);
        BakongTransactionCheckResult result = new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.PAID,
                0,
                "Success",
                "hash-123",
                "dara.sok@aclb",
                "ma_atelier@bkrt",
                "USD",
                new BigDecimal("102.50"),
                "MA-ORD-0001",
                1718000000000L,
                1718000002000L
        );

        String json = redactor.toRedactedJson(result);
        assertTrue(json.contains("\"fromAccountId\":\"da***@aclb\""));
        assertFalse(json.contains("dara.sok@aclb"));
        assertFalse(json.contains(SECRET_TOKEN));
        assertNull(redactor.toRedactedJson(null));
    }

    @Test
    void parsesPaidTransactionWithFloatTimestamps() {
        String responseJson = """
                {
                  "responseCode": 0,
                  "responseMessage": "Getting transaction successfully.",
                  "errorCode": null,
                  "data": {
                    "hash": "9B3D5E11BB",
                    "fromAccountId": "dara.sok@aclb",
                    "toAccountId": "ma_atelier@bkrt",
                    "currency": "USD",
                    "amount": 102.50,
                    "createdDateMs": 1605774370608.0,
                    "acknowledgedDateMs": "1605774422421.0"
                  }
                }
                """;

        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        BakongTransactionCheckResult result = client.checkTransactionByMd5("float-ts-md5");

        assertEquals(BakongTransactionCheckResult.Outcome.PAID, result.outcome());
        assertEquals(1605774370608L, result.createdDateMs());
        assertEquals(1605774422421L, result.acknowledgedDateMs());
        mockServer.verify();
    }

    @Test
    void mapsRealBakongErrorCodeEnvelopeAccurately() {
        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withSuccess("{\"responseCode\":1,\"errorCode\":1,\"responseMessage\":\"Transaction could not be found.\"}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withSuccess("{\"responseCode\":1,\"errorCode\":3,\"responseMessage\":\"Transaction failed.\"}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withSuccess("{\"responseCode\":1,\"errorCode\":6,\"responseMessage\":\"Unauthorized " + SECRET_TOKEN + "\"}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withSuccess("{\"responseCode\":1,\"errorCode\":20,\"responseMessage\":\"Service is currently unavailable.\"}", MediaType.APPLICATION_JSON));

        assertEquals(BakongTransactionCheckResult.Outcome.NOT_FOUND, client.checkTransactionByMd5("md5-ec1").outcome());
        assertEquals(BakongTransactionCheckResult.Outcome.FAILED, client.checkTransactionByMd5("md5-ec3").outcome());

        PaymentProviderException authEx = assertThrows(PaymentProviderException.class,
                () -> client.checkTransactionByMd5("md5-ec6"));
        assertTrue(authEx.getMessage().contains("errorCode 6"));
        assertFalse(authEx.getMessage().contains(SECRET_TOKEN));

        PaymentProviderException unavailEx = assertThrows(PaymentProviderException.class,
                () -> client.checkTransactionByMd5("md5-ec20"));
        assertTrue(unavailEx.getMessage().contains("errorCode 20"));
        assertEquals(5L, unavailEx.getRetryAfterSeconds());
        mockServer.verify();
    }

    @Test
    void retriesTransient503AndSucceedsWhenUpstreamRecovers() {
        properties.getApi().setMaxRetries(2);
        properties.getApi().setRetryBackoffMs(0);

        String unavailableBody = "{\"responseCode\":1,\"responseMessage\":\"Service is currently unavailable. Please try again later.\",\"errorCode\":20,\"data\":null}";
        String paidBody = """
                {
                  "responseCode": 0,
                  "responseMessage": "Success",
                  "data": {
                    "hash": "9B3D5E11CC",
                    "fromAccountId": "dara.sok@aclb",
                    "toAccountId": "ma_atelier@bkrt",
                    "currency": "USD",
                    "amount": "50.00"
                  }
                }
                """;

        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(unavailableBody));
        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withSuccess(paidBody, MediaType.APPLICATION_JSON));

        BakongTransactionCheckResult result = client.checkTransactionByMd5("md5-recover");

        assertEquals(BakongTransactionCheckResult.Outcome.PAID, result.outcome());
        assertEquals("9B3D5E11CC", result.transactionHash());
        mockServer.verify();
    }

    @Test
    void exhaustsRetriesOnPersistent503AndIncludesSafeErrorDetails() {
        properties.getApi().setMaxRetries(2);
        properties.getApi().setRetryBackoffMs(0);

        String unavailableBody = "{\"responseCode\":1,\"responseMessage\":\"Service is currently unavailable. Please try again later.\",\"errorCode\":20,\"data\":null}";
        for (int i = 0; i < 3; i++) {
            mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                    .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(unavailableBody));
        }

        PaymentProviderException ex = assertThrows(PaymentProviderException.class,
                () -> client.checkTransactionByMd5("md5-503-persist"));

        assertTrue(ex.getMessage().contains("503"));
        assertTrue(ex.getMessage().contains("errorCode=20"));
        assertTrue(ex.getMessage().contains("Service is currently unavailable"));
        assertFalse(ex.getMessage().contains(SECRET_TOKEN));
        assertEquals(503, ex.getUpstreamStatus());
        assertEquals(5L, ex.getRetryAfterSeconds());
        mockServer.verify();
    }

    @Test
    void honorsClampedRetryAfterHeaderAndDoesNotRetryNonTransientErrors() {
        properties.getApi().setMaxRetries(0);
        properties.getApi().setRetryBackoffMs(0);

        HttpHeaders retry12 = new HttpHeaders();
        retry12.set(HttpHeaders.RETRY_AFTER, "12");
        HttpHeaders retry999 = new HttpHeaders();
        retry999.set(HttpHeaders.RETRY_AFTER, "999");

        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .headers(retry12)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"responseCode\":1,\"errorCode\":17,\"responseMessage\":\"Too many requests\"}"));
        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .headers(retry999)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"responseCode\":1,\"errorCode\":17,\"responseMessage\":\"Too many requests\"}"));

        PaymentProviderException ex12 = assertThrows(PaymentProviderException.class,
                () -> client.checkTransactionByMd5("md5-429-12"));
        assertEquals(12L, ex12.getRetryAfterSeconds());

        PaymentProviderException ex999 = assertThrows(PaymentProviderException.class,
                () -> client.checkTransactionByMd5("md5-429-999"));
        assertEquals(30L, ex999.getRetryAfterSeconds());
        mockServer.verify();

        mockServer.reset();
        properties.getApi().setMaxRetries(2);
        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("unauthorized"));
        mockServer.expect(requestTo("https://api-bakong.nbc.gov.kh/v1/check_transaction_by_md5"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("server error"));

        assertThrows(PaymentProviderException.class, () -> client.checkTransactionByMd5("md5-401"));
        assertThrows(PaymentProviderException.class, () -> client.checkTransactionByMd5("md5-500-noretry"));
        mockServer.verify();
    }

    @Test
    void paymentConfigNormalizesBaseUrlTrailingSlash() {
        assertEquals("https://api-bakong.nbc.gov.kh", PaymentConfig.normalizeBaseUrl("https://api-bakong.nbc.gov.kh///"));
        assertEquals("https://api-bakong.nbc.gov.kh", PaymentConfig.normalizeBaseUrl("  https://api-bakong.nbc.gov.kh/  "));
        assertEquals("https://api-bakong.nbc.gov.kh", PaymentConfig.normalizeBaseUrl("   "));
    }
}
