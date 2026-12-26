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
import com.ma.backend.modules.cms.service.StoreSettingsService;
import com.ma.backend.modules.payment.config.PaymentMethodProperties;
import com.ma.backend.modules.payment.config.RefundProperties;
import com.ma.backend.modules.payment.enums.PaymentMethod;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class StoreSettingsServiceImpl implements StoreSettingsService {

    public static final BigDecimal DEFAULT_EXCHANGE_RATE_KHR = new BigDecimal("4100.00");
    private static final String BAKONG_UNAVAILABLE_REASON =
            "Bakong KHQR is temporarily unavailable. Please use Cash on Delivery.";
    private static final String COD_UNAVAILABLE_REASON =
            "Cash on Delivery is currently unavailable.";

    private final StoreSettingsRepository storeSettingsRepository;
    private final ShippingPolicyProperties shippingPolicyProperties;
    private final RefundProperties refundProperties;
    private final PaymentMethodProperties paymentMethodProperties;

    @Override
    @Transactional(readOnly = true)
    public PublicStoreSettingsResponse getPublicSettings() {
        StoreSettings settings = resolveOrCreateDefaultTransient();
        EffectivePaymentConfig paymentConfig = resolveEffectivePaymentConfig(settings);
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
                .defaultPaymentMethod(paymentConfig.defaultMethod().name())
                .availablePaymentMethods(toPaymentMethodOptions(paymentConfig))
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

        if (request.getBakongKhqrEnabled() != null
                || request.getCashOnDeliveryEnabled() != null
                || request.getDefaultPaymentMethod() != null) {
            boolean bakongEnabled = request.getBakongKhqrEnabled() != null
                    ? request.getBakongKhqrEnabled()
                    : settings.isBakongKhqrEnabled();
            boolean codEnabled = request.getCashOnDeliveryEnabled() != null
                    ? request.getCashOnDeliveryEnabled()
                    : settings.isCashOnDeliveryEnabled();
            String defaultMethod = request.getDefaultPaymentMethod() != null
                    ? request.getDefaultPaymentMethod()
                    : settings.getDefaultPaymentMethod();
            applyAndValidatePaymentToggles(settings, bakongEnabled, codEnabled, defaultMethod);
        }

        StoreSettings saved = storeSettingsRepository.save(settings);
        return toAdminResponse(saved);
    }

    @Override
    @Transactional
    public AdminStoreSettingsResponse updatePaymentMethods(UpdatePaymentMethodsRequest request) {
        StoreSettings settings = storeSettingsRepository.findFirstByOrderByUpdatedAtAsc()
                .orElseGet(StoreSettings::new);
        applyAndValidatePaymentToggles(
                settings,
                Boolean.TRUE.equals(request.getBakongKhqrEnabled()),
                Boolean.TRUE.equals(request.getCashOnDeliveryEnabled()),
                request.getDefaultPaymentMethod()
        );
        StoreSettings saved = storeSettingsRepository.save(settings);
        return toAdminResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentMethodOptionResponse> getPaymentMethodOptions() {
        EffectivePaymentConfig paymentConfig = resolveEffectivePaymentConfig(resolveOrCreateDefaultTransient());
        return toPaymentMethodOptions(paymentConfig);
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentMethod resolveDefaultPaymentMethod() {
        return resolveEffectivePaymentConfig(resolveOrCreateDefaultTransient()).defaultMethod();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isPaymentMethodEnabled(PaymentMethod method) {
        if (method == null) {
            return false;
        }
        EffectivePaymentConfig config = resolveEffectivePaymentConfig(resolveOrCreateDefaultTransient());
        return switch (method) {
            case BAKONG_KHQR -> config.bakongEnabled();
            case CASH_ON_DELIVERY -> config.codEnabled();
        };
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

    private void applyAndValidatePaymentToggles(
            StoreSettings settings,
            boolean bakongEnabled,
            boolean codEnabled,
            String defaultMethodRaw
    ) {
        PaymentMethod parsedDefault = PaymentMethod.fromValue(defaultMethodRaw);
        if (!bakongEnabled && !codEnabled) {
            throw new BadRequestException("At least one payment method must remain enabled.");
        }
        if ((parsedDefault == PaymentMethod.BAKONG_KHQR && !bakongEnabled)
                || (parsedDefault == PaymentMethod.CASH_ON_DELIVERY && !codEnabled)) {
            throw new BadRequestException("Default payment method must be enabled.");
        }
        settings.setBakongKhqrEnabled(bakongEnabled);
        settings.setCashOnDeliveryEnabled(codEnabled);
        settings.setDefaultPaymentMethod(parsedDefault.name());
    }

    private EffectivePaymentConfig resolveEffectivePaymentConfig(StoreSettings settings) {
        boolean bakong = paymentMethodProperties.getBakongEnabled() != null
                ? paymentMethodProperties.getBakongEnabled()
                : settings.isBakongKhqrEnabled();
        boolean cod = paymentMethodProperties.getCodEnabled() != null
                ? paymentMethodProperties.getCodEnabled()
                : settings.isCashOnDeliveryEnabled();
        if (!bakong && !cod) {
            cod = true;
        }

        PaymentMethod envDefault = paymentMethodProperties.resolvedDefaultMethodOverride();
        PaymentMethod configuredDefault = envDefault != null
                ? envDefault
                : parseStoredDefaultOrFallback(settings.getDefaultPaymentMethod());

        if ((configuredDefault == PaymentMethod.BAKONG_KHQR && !bakong)
                || (configuredDefault == PaymentMethod.CASH_ON_DELIVERY && !cod)) {
            configuredDefault = cod ? PaymentMethod.CASH_ON_DELIVERY : PaymentMethod.BAKONG_KHQR;
        }
        return new EffectivePaymentConfig(bakong, cod, configuredDefault);
    }

    private PaymentMethod parseStoredDefaultOrFallback(String raw) {
        if (!StringUtils.hasText(raw)) {
            return PaymentMethod.BAKONG_KHQR;
        }
        try {
            return PaymentMethod.fromValue(raw);
        } catch (BadRequestException ignored) {
            return PaymentMethod.BAKONG_KHQR;
        }
    }

    private List<PaymentMethodOptionResponse> toPaymentMethodOptions(EffectivePaymentConfig config) {
        PaymentMethodOptionResponse bakong = PaymentMethodOptionResponse.builder()
                .code(PaymentMethod.BAKONG_KHQR.name())
                .label(PaymentMethod.BAKONG_KHQR.getLabel())
                .description(PaymentMethod.BAKONG_KHQR.getDescription())
                .enabled(config.bakongEnabled())
                .isDefault(config.defaultMethod() == PaymentMethod.BAKONG_KHQR)
                .unavailableReason(config.bakongEnabled() ? null : BAKONG_UNAVAILABLE_REASON)
                .build();

        PaymentMethodOptionResponse cod = PaymentMethodOptionResponse.builder()
                .code(PaymentMethod.CASH_ON_DELIVERY.name())
                .label(PaymentMethod.CASH_ON_DELIVERY.getLabel())
                .description(PaymentMethod.CASH_ON_DELIVERY.getDescription())
                .enabled(config.codEnabled())
                .isDefault(config.defaultMethod() == PaymentMethod.CASH_ON_DELIVERY)
                .unavailableReason(config.codEnabled() ? null : COD_UNAVAILABLE_REASON)
                .build();

        return List.of(bakong, cod);
    }

    private StoreSettings resolveOrCreateDefaultTransient() {
        return storeSettingsRepository.findFirstByOrderByUpdatedAtAsc()
                .orElseGet(StoreSettings::new);
    }

    private AdminStoreSettingsResponse toAdminResponse(StoreSettings settings) {
        EffectivePaymentConfig paymentConfig = resolveEffectivePaymentConfig(settings);
        return AdminStoreSettingsResponse.builder()
                .id(settings.getId())
                .storeName(settings.getStoreName())
                .supportEmail(settings.getSupportEmail())
                .supportPhone(settings.getSupportPhone())
                .currency(settings.getCurrency())
                .exchangeRateKhr(settings.getExchangeRateKhr())
                .vatNumber(settings.getVatNumber())
                .autoAssignCouriers(settings.isAutoAssignCouriers())
                .bakongKhqrEnabled(settings.isBakongKhqrEnabled())
                .cashOnDeliveryEnabled(settings.isCashOnDeliveryEnabled())
                .defaultPaymentMethod(paymentConfig.defaultMethod().name())
                .availablePaymentMethods(toPaymentMethodOptions(paymentConfig))
                .updatedAt(settings.getUpdatedAt())
                .build();
    }

    private record EffectivePaymentConfig(
            boolean bakongEnabled,
            boolean codEnabled,
            PaymentMethod defaultMethod
    ) {}
}
