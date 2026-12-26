package com.ma.backend.modules.cms.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.config.ShippingPolicyProperties;
import com.ma.backend.modules.cms.dto.request.UpdatePaymentMethodsRequest;
import com.ma.backend.modules.cms.dto.request.UpdateStoreSettingsRequest;
import com.ma.backend.modules.cms.dto.response.AdminStoreSettingsResponse;
import com.ma.backend.modules.cms.dto.response.PaymentMethodOptionResponse;
import com.ma.backend.modules.cms.dto.response.PublicStoreSettingsResponse;
import com.ma.backend.modules.cms.entity.StoreSettings;
import com.ma.backend.modules.cms.repository.StoreSettingsRepository;
import com.ma.backend.modules.payment.config.PaymentMethodProperties;
import com.ma.backend.modules.payment.config.RefundProperties;
import com.ma.backend.modules.payment.enums.PaymentMethod;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StoreSettingsServiceImplTest {

    @Mock
    private StoreSettingsRepository storeSettingsRepository;

    private PaymentMethodProperties paymentMethodProperties;
    private StoreSettingsServiceImpl service;

    @BeforeEach
    void setUp() {
        paymentMethodProperties = new PaymentMethodProperties();
        service = new StoreSettingsServiceImpl(
                storeSettingsRepository,
                new ShippingPolicyProperties(),
                new RefundProperties(),
                paymentMethodProperties
        );
    }

    @Test
    void getPublicSettingsAndExchangeRateReturnDefaultsWhenTableEmpty() {
        when(storeSettingsRepository.findFirstByOrderByUpdatedAtAsc()).thenReturn(Optional.empty());

        PublicStoreSettingsResponse publicSettings = service.getPublicSettings();
        assertEquals("MA Atelier", publicSettings.getStoreName());
        assertEquals(new BigDecimal("4100.00"), service.getActiveExchangeRateKhr());
        assertEquals(new BigDecimal("2.50"), publicSettings.getStandardShippingFee());
        assertEquals(new BigDecimal("100.00"), publicSettings.getFreeShippingThreshold());
        assertEquals(2, publicSettings.getEstimatedShipBusinessDays());
        assertEquals(7, publicSettings.getRefundWindowDays());
        assertTrue(publicSettings.getRefundPolicySummary().contains("7 days"));
        assertEquals("BAKONG_KHQR", publicSettings.getDefaultPaymentMethod());
        assertEquals(2, publicSettings.getAvailablePaymentMethods().size());
        assertTrue(publicSettings.getAvailablePaymentMethods().get(0).isEnabled());
        assertTrue(publicSettings.getAvailablePaymentMethods().get(1).isEnabled());
        assertNull(publicSettings.getAvailablePaymentMethods().get(0).getUnavailableReason());
    }

    @Test
    void updateSettingsPersistsNewValuesAndUpdatesExchangeRate() {
        StoreSettings existing = new StoreSettings();
        existing.setId(UUID.randomUUID());

        when(storeSettingsRepository.findFirstByOrderByUpdatedAtAsc()).thenReturn(Optional.of(existing));
        when(storeSettingsRepository.save(any(StoreSettings.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateStoreSettingsRequest req = UpdateStoreSettingsRequest.builder()
                .storeName("MA Flagship")
                .supportEmail("help@ma-atelier.com")
                .supportPhone("+855 23 555 666")
                .currency("usd")
                .exchangeRateKhr(new BigDecimal("4080.5"))
                .vatNumber("KH-VAT-009")
                .autoAssignCouriers(false)
                .build();

        AdminStoreSettingsResponse updated = service.updateSettings(req);
        assertEquals("MA Flagship", updated.getStoreName());
        assertEquals("USD", updated.getCurrency());
        assertEquals(new BigDecimal("4080.50"), updated.getExchangeRateKhr());
        assertFalse(updated.isAutoAssignCouriers());
        assertTrue(updated.isBakongKhqrEnabled());
        assertTrue(updated.isCashOnDeliveryEnabled());
    }

    @Test
    void updatePaymentMethodsDisablesBakongAndSwitchesDefaultToCod() {
        StoreSettings existing = new StoreSettings();
        existing.setId(UUID.randomUUID());

        when(storeSettingsRepository.findFirstByOrderByUpdatedAtAsc()).thenReturn(Optional.of(existing));
        when(storeSettingsRepository.save(any(StoreSettings.class))).thenAnswer(inv -> inv.getArgument(0));

        AdminStoreSettingsResponse updated = service.updatePaymentMethods(
                UpdatePaymentMethodsRequest.builder()
                        .bakongKhqrEnabled(false)
                        .cashOnDeliveryEnabled(true)
                        .defaultPaymentMethod("CASH_ON_DELIVERY")
                        .build()
        );

        assertFalse(updated.isBakongKhqrEnabled());
        assertTrue(updated.isCashOnDeliveryEnabled());
        assertEquals("CASH_ON_DELIVERY", updated.getDefaultPaymentMethod());

        List<PaymentMethodOptionResponse> options = updated.getAvailablePaymentMethods();
        assertEquals(2, options.size());
        assertFalse(options.get(0).isEnabled());
        assertNotNull(options.get(0).getUnavailableReason());
        assertTrue(options.get(1).isEnabled());
        assertTrue(Boolean.TRUE.equals(options.get(1).getIsDefault()));

        assertFalse(service.isPaymentMethodEnabled(PaymentMethod.BAKONG_KHQR));
        assertTrue(service.isPaymentMethodEnabled(PaymentMethod.CASH_ON_DELIVERY));
        assertEquals(PaymentMethod.CASH_ON_DELIVERY, service.resolveDefaultPaymentMethod());
    }

    @Test
    void updatePaymentMethodsRejectsDisablingBothOrDisabledDefault() {
        StoreSettings existing = new StoreSettings();
        when(storeSettingsRepository.findFirstByOrderByUpdatedAtAsc()).thenReturn(Optional.of(existing));

        assertThrows(BadRequestException.class, () -> service.updatePaymentMethods(
                UpdatePaymentMethodsRequest.builder()
                        .bakongKhqrEnabled(false)
                        .cashOnDeliveryEnabled(false)
                        .defaultPaymentMethod("CASH_ON_DELIVERY")
                        .build()
        ));

        assertThrows(BadRequestException.class, () -> service.updatePaymentMethods(
                UpdatePaymentMethodsRequest.builder()
                        .bakongKhqrEnabled(false)
                        .cashOnDeliveryEnabled(true)
                        .defaultPaymentMethod("BAKONG_KHQR")
                        .build()
        ));
    }

    @Test
    void envOverridesTakePrecedenceOverDatabaseSettingsAndAutoFallbackDefault() {
        StoreSettings existing = new StoreSettings();
        existing.setBakongKhqrEnabled(true);
        existing.setCashOnDeliveryEnabled(true);
        existing.setDefaultPaymentMethod("BAKONG_KHQR");
        when(storeSettingsRepository.findFirstByOrderByUpdatedAtAsc()).thenReturn(Optional.of(existing));

        paymentMethodProperties.setBakongEnabled(false);

        PublicStoreSettingsResponse publicSettings = service.getPublicSettings();
        assertEquals("CASH_ON_DELIVERY", publicSettings.getDefaultPaymentMethod());
        assertEquals(2, publicSettings.getAvailablePaymentMethods().size());
        assertFalse(publicSettings.getAvailablePaymentMethods().get(0).isEnabled());
        assertNotNull(publicSettings.getAvailablePaymentMethods().get(0).getUnavailableReason());
        assertTrue(publicSettings.getAvailablePaymentMethods().get(1).isEnabled());
        assertTrue(Boolean.TRUE.equals(publicSettings.getAvailablePaymentMethods().get(1).getIsDefault()));
    }
}
