package com.ma.backend.modules.payment.client;

import com.ma.backend.common.exception.PaymentProviderException;
import com.ma.backend.modules.payment.config.BakongProperties;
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
}
