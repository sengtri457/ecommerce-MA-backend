package com.ma.backend.config;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ShippingPolicyPropertiesTest {

    @Test
    void calculateShippingFeeRespectsThresholdAndInvalidFallbacks() {
        ShippingPolicyProperties properties = new ShippingPolicyProperties();

        assertEquals(new BigDecimal("0.00"), properties.calculateShippingFee(null));
        assertEquals(new BigDecimal("0.00"), properties.calculateShippingFee(BigDecimal.ZERO));
        assertEquals(new BigDecimal("0.00"), properties.calculateShippingFee(new BigDecimal("-5.00")));
        assertEquals(new BigDecimal("2.50"), properties.calculateShippingFee(new BigDecimal("99.99")));
        assertEquals(new BigDecimal("0.00"), properties.calculateShippingFee(new BigDecimal("100.00")));
        assertEquals(new BigDecimal("0.00"), properties.calculateShippingFee(new BigDecimal("150.00")));

        properties.setStandardFee(new BigDecimal("4.5"));
        properties.setFreeThreshold(new BigDecimal("75"));
        assertEquals(new BigDecimal("4.50"), properties.calculateShippingFee(new BigDecimal("74.99")));
        assertEquals(new BigDecimal("0.00"), properties.calculateShippingFee(new BigDecimal("75.00")));

        properties.setStandardFee(new BigDecimal("-1.00"));
        properties.setFreeThreshold(null);
        properties.setEstimatedShipBusinessDays(0);
        properties.setTimezone("Invalid/Timezone");
        assertEquals(new BigDecimal("2.50"), properties.resolvedStandardFee());
        assertEquals(new BigDecimal("100.00"), properties.resolvedFreeThreshold());
        assertEquals(2, properties.resolvedEstimatedShipBusinessDays());
        assertEquals(ZoneId.of("Asia/Phnom_Penh"), properties.resolvedZoneId());
    }

    @Test
    void calculateEstimatedShipDateSkipsWeekendsInPhnomPenhTimezone() {
        ShippingPolicyProperties properties = new ShippingPolicyProperties();

        // Wed 2026-12-16 10:00 ICT -> Fri 2026-12-18
        assertEquals(
                LocalDate.of(2026, 12, 18),
                properties.calculateEstimatedShipDate(Instant.parse("2026-12-16T03:00:00Z"))
        );

        // Thu 2026-12-17 10:00 ICT -> Mon 2026-12-21 (skips Sat/Sun)
        assertEquals(
                LocalDate.of(2026, 12, 21),
                properties.calculateEstimatedShipDate(Instant.parse("2026-12-17T03:00:00Z"))
        );

        // Fri 2026-12-18 10:00 ICT -> Tue 2026-12-22
        assertEquals(
                LocalDate.of(2026, 12, 22),
                properties.calculateEstimatedShipDate(Instant.parse("2026-12-18T03:00:00Z"))
        );

        // Sat 2026-12-19 10:00 ICT -> Tue 2026-12-22
        assertEquals(
                LocalDate.of(2026, 12, 22),
                properties.calculateEstimatedShipDate(Instant.parse("2026-12-19T03:00:00Z"))
        );

        // Sun 2026-12-20 10:00 ICT -> Tue 2026-12-22
        assertEquals(
                LocalDate.of(2026, 12, 22),
                properties.calculateEstimatedShipDate(Instant.parse("2026-12-20T03:00:00Z"))
        );

        // Late-UTC rollover: 2026-12-16T18:00:00Z is Thu 2026-12-17 01:00 ICT -> Mon 2026-12-21
        assertEquals(
                LocalDate.of(2026, 12, 21),
                properties.calculateEstimatedShipDate(Instant.parse("2026-12-16T18:00:00Z"))
        );
    }
}
