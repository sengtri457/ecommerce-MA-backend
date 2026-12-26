package com.ma.backend.modules.payment.enums;

import com.ma.backend.common.exception.BadRequestException;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

public enum PaymentMethod {
    BAKONG_KHQR("Bakong KHQR", "Scan KHQR with any Bakong-supported banking app"),
    CASH_ON_DELIVERY("Cash on Delivery", "Pay with cash when your order is delivered");

    private final String label;
    private final String description;

    PaymentMethod(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }

    public static PaymentMethod fromValue(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw new BadRequestException("Payment method is required. Supported values: " + supportedValues() + ".");
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (PaymentMethod method : values()) {
            if (method.name().equals(normalized)) {
                return method;
            }
        }
        throw new BadRequestException(
                "Unsupported payment method '" + raw.trim() + "'. Supported values: " + supportedValues() + "."
        );
    }

    private static String supportedValues() {
        return Arrays.stream(values())
                .map(Enum::name)
                .collect(Collectors.joining(", "));
    }
}
