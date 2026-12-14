package com.ma.backend.modules.payment.khqr;

import com.ma.backend.common.exception.BadRequestException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

@Component
public class EmvKhqrPayloadGenerator implements KhqrPayloadGenerator {

    private static final String CURRENCY_USD = "840";
    private static final String CURRENCY_KHR = "116";

    @Override
    public GeneratedKhqr generateDynamicKhqr(KhqrGenerationRequest request) {
        validate(request);

        String currencyCode = resolveCurrencyCode(request.currency());
        String formattedAmount = formatAmount(request.amount(), request.currency());
        String accountTag = buildMerchantAccountTag(request);
        String merchantName = truncate(request.merchantName().trim(), 25);
        String merchantCity = truncate(request.merchantCity().trim(), 15);
        String billNumber = truncate(request.billNumber().trim(), 25);

        String additionalData = tlv("01", billNumber);
        String timestampData = tlv("00", String.valueOf(request.createdAt().toEpochMilli()))
                + tlv("01", String.valueOf(request.expiresAt().toEpochMilli()));

        String bodyWithoutCrc = tlv("00", "01")
                + tlv("01", "12")
                + accountTag
                + tlv("52", "5999")
                + tlv("53", currencyCode)
                + tlv("54", formattedAmount)
                + tlv("58", "KH")
                + tlv("59", merchantName)
                + tlv("60", merchantCity)
                + tlv("62", additionalData)
                + tlv("99", timestampData)
                + "6304";

        String crc = computeCrc16Ccitt(bodyWithoutCrc);
        String qrPayload = bodyWithoutCrc + crc;
        String md5 = computeMd5Hex(qrPayload);
        String deepLink = buildDeepLink(request.deepLinkBaseUrl(), qrPayload);

        return new GeneratedKhqr(qrPayload, md5, deepLink);
    }

    static String computeCrc16Ccitt(String input) {
        // EMVCo CRC-16/CCITT-FALSE: polynomial 0x1021, initial value 0xFFFF.
        int crc = 0xFFFF;
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        for (byte b : bytes) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) {
                if ((crc & 0x8000) != 0) {
                    crc = ((crc << 1) ^ 0x1021) & 0xFFFF;
                } else {
                    crc = (crc << 1) & 0xFFFF;
                }
            }
        }
        return String.format(Locale.ROOT, "%04X", crc & 0xFFFF);
    }

    private void validate(KhqrGenerationRequest request) {
        if (request == null) {
            throw new BadRequestException("KHQR generation request is required.");
        }
        if (!StringUtils.hasText(request.merchantAccountId())) {
            throw new BadRequestException("Merchant Bakong account ID is required.");
        }
        if (!StringUtils.hasText(request.merchantName()) || !StringUtils.hasText(request.merchantCity())) {
            throw new BadRequestException("Merchant name and city are required.");
        }
        if (!StringUtils.hasText(request.billNumber())) {
            throw new BadRequestException("Order bill number is required.");
        }
        if (request.amount() == null || request.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("Payment amount must be positive.");
        }
        if (request.createdAt() == null || request.expiresAt() == null
                || !request.expiresAt().isAfter(request.createdAt())) {
            throw new BadRequestException("KHQR expiry timestamp must be after creation timestamp.");
        }
    }

    private String resolveCurrencyCode(String currency) {
        if ("USD".equalsIgnoreCase(currency)) {
            return CURRENCY_USD;
        }
        if ("KHR".equalsIgnoreCase(currency)) {
            return CURRENCY_KHR;
        }
        throw new BadRequestException("Unsupported KHQR currency: " + currency);
    }

    private String formatAmount(BigDecimal amount, String currency) {
        if ("KHR".equalsIgnoreCase(currency)) {
            return amount.setScale(0, RoundingMode.HALF_UP).toPlainString();
        }
        return amount.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private String buildMerchantAccountTag(KhqrGenerationRequest request) {
        StringBuilder inner = new StringBuilder();
        inner.append(tlv("00", truncate(request.merchantAccountId().trim(), 32)));
        if ("MERCHANT".equalsIgnoreCase(request.accountType())) {
            if (StringUtils.hasText(request.merchantId())) {
                inner.append(tlv("01", truncate(request.merchantId().trim(), 32)));
            }
            if (StringUtils.hasText(request.acquiringBank())) {
                inner.append(tlv("02", truncate(request.acquiringBank().trim(), 32)));
            }
            return tlv("30", inner.toString());
        }
        return tlv("29", inner.toString());
    }

    private String tlv(String tag, String value) {
        int byteLen = value.getBytes(StandardCharsets.UTF_8).length;
        if (byteLen > 99) {
            throw new BadRequestException("KHQR TLV field " + tag + " exceeds 99 bytes.");
        }
        return tag + String.format(Locale.ROOT, "%02d", byteLen) + value;
    }

    private String truncate(String value, int maxLen) {
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }

    private String computeMd5Hex(String payload) {
        try {
            MessageDigest md5 = MessageDigest.getInstance("MD5");
            return HexFormat.of().formatHex(md5.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("MD5 algorithm unavailable.", ex);
        }
    }

    private String buildDeepLink(String baseUrl, String qrPayload) {
        if (!StringUtils.hasText(baseUrl)) {
            return null;
        }
        String separator = baseUrl.contains("?") ? "&" : "?";
        return baseUrl.trim() + separator + "qr=" + URLEncoder.encode(qrPayload, StandardCharsets.UTF_8);
    }
}
