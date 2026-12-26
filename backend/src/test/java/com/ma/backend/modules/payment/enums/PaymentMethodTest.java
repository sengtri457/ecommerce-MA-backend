package com.ma.backend.modules.payment.enums;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.modules.payment.config.PaymentMethodProperties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentMethodTest {

    @Test
    void fromValueParsesSupportedMethodsCaseInsensitively() {
        assertEquals(PaymentMethod.BAKONG_KHQR, PaymentMethod.fromValue("BAKONG_KHQR"));
        assertEquals(PaymentMethod.BAKONG_KHQR, PaymentMethod.fromValue("  bakong_khqr "));
        assertEquals(PaymentMethod.CASH_ON_DELIVERY, PaymentMethod.fromValue("CASH_ON_DELIVERY"));
        assertEquals(PaymentMethod.CASH_ON_DELIVERY, PaymentMethod.fromValue("cash_on_delivery"));

        assertFalse(PaymentMethod.BAKONG_KHQR.getLabel().isBlank());
        assertFalse(PaymentMethod.BAKONG_KHQR.getDescription().isBlank());
        assertFalse(PaymentMethod.CASH_ON_DELIVERY.getLabel().isBlank());
        assertFalse(PaymentMethod.CASH_ON_DELIVERY.getDescription().isBlank());
    }

    @Test
    void fromValueRejectsBlankAndUnsupportedMethods() {
        assertThrows(BadRequestException.class, () -> PaymentMethod.fromValue(null));
        assertThrows(BadRequestException.class, () -> PaymentMethod.fromValue("   "));

        BadRequestException ex = assertThrows(
                BadRequestException.class,
                () -> PaymentMethod.fromValue("CREDIT_CARD")
        );
        assertTrue(ex.getMessage().contains("BAKONG_KHQR"));
        assertTrue(ex.getMessage().contains("CASH_ON_DELIVERY"));
    }

    @Test
    void paymentMethodPropertiesResolvesOptionalOverrides() {
        PaymentMethodProperties properties = new PaymentMethodProperties();
        assertNull(properties.getBakongEnabled());
        assertNull(properties.getCodEnabled());
        assertNull(properties.getDefaultMethod());
        assertNull(properties.resolvedDefaultMethodOverride());

        properties.setDefaultMethod("   ");
        assertNull(properties.resolvedDefaultMethodOverride());

        properties.setDefaultMethod("cash_on_delivery");
        assertEquals(PaymentMethod.CASH_ON_DELIVERY, properties.resolvedDefaultMethodOverride());

        properties.setDefaultMethod("INVALID_METHOD");
        assertThrows(BadRequestException.class, properties::resolvedDefaultMethodOverride);
    }
}
