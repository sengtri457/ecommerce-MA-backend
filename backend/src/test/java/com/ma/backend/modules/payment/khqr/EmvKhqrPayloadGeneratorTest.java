package com.ma.backend.modules.payment.khqr;

import com.ma.backend.common.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmvKhqrPayloadGeneratorTest {

    private final EmvKhqrPayloadGenerator generator = new EmvKhqrPayloadGenerator();

    @Test
    void generatesValidDynamicUsdIndividualKhqrWithValidCrcAndMd5() throws Exception {
        Instant createdAt = Instant.parse("2026-12-14T10:00:00Z");
        Instant expiresAt = createdAt.plusSeconds(900);

        GeneratedKhqr generated = generator.generateDynamicKhqr(new KhqrGenerationRequest(
                "ma_atelier@bkrt",
                "INDIVIDUAL",
                null,
                null,
                "MA Atelier",
                "Phnom Penh",
                "MA-ORD-0001",
                new BigDecimal("102.50"),
                "USD",
                createdAt,
                expiresAt,
                null
        ));

        String payload = generated.qrPayload();
        assertTrue(payload.startsWith("000201010212"));
        assertTrue(payload.contains("29190015ma_atelier@bkrt"));
        assertTrue(payload.contains("5303840"));
        assertTrue(payload.contains("5405102.5"));
        assertTrue(payload.contains("5802KH"));
        assertTrue(payload.contains("MA-ORD-0001"));
        assertTrue(payload.contains(String.valueOf(createdAt.toEpochMilli())));
        assertTrue(payload.contains(String.valueOf(expiresAt.toEpochMilli())));

        String bodyWithoutCrc = payload.substring(0, payload.length() - 4);
        String actualCrc = payload.substring(payload.length() - 4);
        assertEquals(EmvKhqrPayloadGenerator.computeCrc16Ccitt(bodyWithoutCrc), actualCrc);

        String expectedMd5 = HexFormat.of().formatHex(
                MessageDigest.getInstance("MD5").digest(payload.getBytes(StandardCharsets.UTF_8))
        );
        assertEquals(expectedMd5, generated.md5());
        assertEquals(32, generated.md5().length());
        assertNull(generated.deepLink());
    }

    @Test
    void generatesKhrMerchantKhqrWithIntegerAmountAndDeepLink() {
        Instant createdAt = Instant.parse("2026-12-14T10:00:00Z");
        Instant expiresAt = createdAt.plusSeconds(900);

        GeneratedKhqr generated = generator.generateDynamicKhqr(new KhqrGenerationRequest(
                "ma_merchant@aclb",
                "MERCHANT",
                "MERCH-01",
                "ACLEDA",
                "MA Atelier",
                "Phnom Penh",
                "MA-ORD-0002",
                new BigDecimal("41000.00"),
                "KHR",
                createdAt,
                expiresAt,
                "https://bakong.nbc.gov.kh/pay"
        ));

        String payload = generated.qrPayload();
        assertTrue(payload.contains("30420016ma_merchant@aclb0108MERCH-010206ACLEDA"));
        assertTrue(payload.contains("5303116"));
        assertTrue(payload.contains("540541000"));
        assertNotNull(generated.deepLink());
        assertTrue(generated.deepLink().startsWith("https://bakong.nbc.gov.kh/pay?qr="));
    }

    @Test
    void rejectsInvalidInputs() {
        Instant createdAt = Instant.parse("2026-12-14T10:00:00Z");
        Instant expiresAt = createdAt.plusSeconds(900);

        assertThrows(BadRequestException.class, () -> generator.generateDynamicKhqr(new KhqrGenerationRequest(
                " ", "INDIVIDUAL", null, null, "MA Atelier", "Phnom Penh",
                "MA-1", new BigDecimal("10.00"), "USD", createdAt, expiresAt, null
        )));
        assertThrows(BadRequestException.class, () -> generator.generateDynamicKhqr(new KhqrGenerationRequest(
                "ma@bkrt", "INDIVIDUAL", null, null, "MA Atelier", "Phnom Penh",
                "MA-1", BigDecimal.ZERO, "USD", createdAt, expiresAt, null
        )));
        assertThrows(BadRequestException.class, () -> generator.generateDynamicKhqr(new KhqrGenerationRequest(
                "ma@bkrt", "INDIVIDUAL", null, null, "MA Atelier", "Phnom Penh",
                "MA-1", new BigDecimal("10.00"), "EUR", createdAt, expiresAt, null
        )));
        assertThrows(BadRequestException.class, () -> generator.generateDynamicKhqr(new KhqrGenerationRequest(
                "ma@bkrt", "INDIVIDUAL", null, null, "MA Atelier", "Phnom Penh",
                "MA-1", new BigDecimal("10.00"), "USD", expiresAt, createdAt, null
        )));
    }
}
