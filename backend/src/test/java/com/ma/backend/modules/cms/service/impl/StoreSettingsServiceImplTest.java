package com.ma.backend.modules.cms.service.impl;

import com.ma.backend.config.ShippingPolicyProperties;
import com.ma.backend.modules.cms.dto.request.UpdateStoreSettingsRequest;
import com.ma.backend.modules.cms.dto.response.AdminStoreSettingsResponse;
import com.ma.backend.modules.cms.dto.response.PublicStoreSettingsResponse;
import com.ma.backend.modules.cms.entity.StoreSettings;
import com.ma.backend.modules.cms.repository.StoreSettingsRepository;
import com.ma.backend.modules.payment.config.RefundProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StoreSettingsServiceImplTest {

    @Mock
    private StoreSettingsRepository storeSettingsRepository;

    private StoreSettingsServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new StoreSettingsServiceImpl(
                storeSettingsRepository,
                new ShippingPolicyProperties(),
                new RefundProperties()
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
    }
}
