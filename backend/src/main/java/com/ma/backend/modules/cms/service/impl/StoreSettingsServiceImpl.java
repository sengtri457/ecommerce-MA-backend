package com.ma.backend.modules.cms.service.impl;

import com.ma.backend.config.ShippingPolicyProperties;
import com.ma.backend.modules.cms.dto.request.UpdateStoreSettingsRequest;
import com.ma.backend.modules.cms.dto.response.AdminStoreSettingsResponse;
import com.ma.backend.modules.cms.dto.response.PublicStoreSettingsResponse;
import com.ma.backend.modules.cms.entity.StoreSettings;
import com.ma.backend.modules.cms.repository.StoreSettingsRepository;
import com.ma.backend.modules.cms.service.StoreSettingsService;
import com.ma.backend.modules.payment.config.RefundProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class StoreSettingsServiceImpl implements StoreSettingsService {

    public static final BigDecimal DEFAULT_EXCHANGE_RATE_KHR = new BigDecimal("4100.00");

    private final StoreSettingsRepository storeSettingsRepository;
    private final ShippingPolicyProperties shippingPolicyProperties;
    private final RefundProperties refundProperties;

    @Override
    @Transactional(readOnly = true)
    public PublicStoreSettingsResponse getPublicSettings() {
        StoreSettings settings = resolveOrCreateDefaultTransient();
        return PublicStoreSettingsResponse.builder()
                .storeName(settings.getStoreName())
                .supportEmail(settings.getSupportEmail())
                .supportPhone(settings.getSupportPhone())
                .currency(settings.getCurrency())
                .exchangeRateKhr(settings.getExchangeRateKhr())
                .standardShippingFee(shippingPolicyProperties.resolvedStandardFee())
                .freeShippingThreshold(shippingPolicyProperties.resolvedFreeThreshold())
                .estimatedShipBusinessDays(shippingPolicyProperties.resolvedEstimatedShipBusinessDays())
                .refundWindowDays(refundProperties.resolvedWindowDays())
                .refundPolicySummary(refundProperties.refundPolicySummary())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public AdminStoreSettingsResponse getAdminSettings() {
        return toAdminResponse(resolveOrCreateDefaultTransient());
    }

    @Override
    @Transactional
    public AdminStoreSettingsResponse updateSettings(UpdateStoreSettingsRequest request) {
        StoreSettings settings = storeSettingsRepository.findFirstByOrderByUpdatedAtAsc()
                .orElseGet(StoreSettings::new);
        settings.setStoreName(request.getStoreName().trim());
        settings.setSupportEmail(request.getSupportEmail().trim());
        settings.setSupportPhone(request.getSupportPhone().trim());
        settings.setCurrency(request.getCurrency().trim().toUpperCase(Locale.ROOT));
        settings.setExchangeRateKhr(request.getExchangeRateKhr().setScale(2, RoundingMode.HALF_UP));
        settings.setVatNumber(StringUtils.hasText(request.getVatNumber()) ? request.getVatNumber().trim() : null);
        settings.setAutoAssignCouriers(Boolean.TRUE.equals(request.getAutoAssignCouriers()));

        StoreSettings saved = storeSettingsRepository.save(settings);
        return toAdminResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal getActiveExchangeRateKhr() {
        BigDecimal configured = resolveOrCreateDefaultTransient().getExchangeRateKhr();
        if (configured == null || configured.compareTo(BigDecimal.ZERO) <= 0) {
            return DEFAULT_EXCHANGE_RATE_KHR;
        }
        return configured.setScale(2, RoundingMode.HALF_UP);
    }

    private StoreSettings resolveOrCreateDefaultTransient() {
        return storeSettingsRepository.findFirstByOrderByUpdatedAtAsc()
                .orElseGet(StoreSettings::new);
    }

    private AdminStoreSettingsResponse toAdminResponse(StoreSettings settings) {
        return AdminStoreSettingsResponse.builder()
                .id(settings.getId())
                .storeName(settings.getStoreName())
                .supportEmail(settings.getSupportEmail())
                .supportPhone(settings.getSupportPhone())
                .currency(settings.getCurrency())
                .exchangeRateKhr(settings.getExchangeRateKhr())
                .vatNumber(settings.getVatNumber())
                .autoAssignCouriers(settings.isAutoAssignCouriers())
                .updatedAt(settings.getUpdatedAt())
                .build();
    }
}
