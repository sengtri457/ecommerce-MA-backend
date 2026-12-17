package com.ma.backend.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Shared shipping fee and estimated ship-date calculation policy.
 */
@Component
@Getter
@Setter
@ConfigurationProperties(prefix = "app.shipping")
public class ShippingPolicyProperties {

    public static final BigDecimal DEFAULT_STANDARD_FEE = new BigDecimal("2.50");
    public static final BigDecimal DEFAULT_FREE_THRESHOLD = new BigDecimal("100.00");
    public static final int DEFAULT_ESTIMATED_SHIP_BUSINESS_DAYS = 2;
    public static final String DEFAULT_TIMEZONE = "Asia/Phnom_Penh";

    private BigDecimal standardFee = DEFAULT_STANDARD_FEE;
    private BigDecimal freeThreshold = DEFAULT_FREE_THRESHOLD;
    private int estimatedShipBusinessDays = DEFAULT_ESTIMATED_SHIP_BUSINESS_DAYS;
    private String timezone = DEFAULT_TIMEZONE;

    public BigDecimal resolvedStandardFee() {
        if (standardFee != null && standardFee.compareTo(BigDecimal.ZERO) >= 0) {
            return standardFee.setScale(2, RoundingMode.HALF_UP);
        }
        return DEFAULT_STANDARD_FEE;
    }

    public BigDecimal resolvedFreeThreshold() {
        if (freeThreshold != null && freeThreshold.compareTo(BigDecimal.ZERO) >= 0) {
            return freeThreshold.setScale(2, RoundingMode.HALF_UP);
        }
        return DEFAULT_FREE_THRESHOLD;
    }

    public int resolvedEstimatedShipBusinessDays() {
        return estimatedShipBusinessDays > 0 ? estimatedShipBusinessDays : DEFAULT_ESTIMATED_SHIP_BUSINESS_DAYS;
    }

    public ZoneId resolvedZoneId() {
        if (StringUtils.hasText(timezone)) {
            try {
                return ZoneId.of(timezone.trim());
            } catch (DateTimeException ignored) {
                return ZoneId.of(DEFAULT_TIMEZONE);
            }
        }
        return ZoneId.of(DEFAULT_TIMEZONE);
    }

    public BigDecimal calculateShippingFee(BigDecimal subtotal) {
        if (subtotal == null
                || subtotal.compareTo(BigDecimal.ZERO) <= 0
                || subtotal.compareTo(resolvedFreeThreshold()) >= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return resolvedStandardFee();
    }

    public LocalDate calculateEstimatedShipDate(Instant referenceTime) {
        Instant effective = referenceTime != null ? referenceTime : Instant.now();
        LocalDate date = effective.atZone(resolvedZoneId()).toLocalDate();
        int remainingBusinessDays = resolvedEstimatedShipBusinessDays();
        while (remainingBusinessDays > 0) {
            date = date.plusDays(1);
            DayOfWeek day = date.getDayOfWeek();
            if (day != DayOfWeek.SATURDAY && day != DayOfWeek.SUNDAY) {
                remainingBusinessDays--;
            }
        }
        return date;
    }
}
