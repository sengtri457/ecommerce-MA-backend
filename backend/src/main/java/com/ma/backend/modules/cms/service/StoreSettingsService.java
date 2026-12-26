package com.ma.backend.modules.cms.service;

import com.ma.backend.modules.cms.dto.request.UpdatePaymentMethodsRequest;
import com.ma.backend.modules.cms.dto.request.UpdateStoreSettingsRequest;
import com.ma.backend.modules.cms.dto.response.AdminStoreSettingsResponse;
import com.ma.backend.modules.cms.dto.response.PaymentMethodOptionResponse;
import com.ma.backend.modules.cms.dto.response.PublicStoreSettingsResponse;
import com.ma.backend.modules.payment.enums.PaymentMethod;

import java.math.BigDecimal;
import java.util.List;

public interface StoreSettingsService {

    PublicStoreSettingsResponse getPublicSettings();

    AdminStoreSettingsResponse getAdminSettings();

    AdminStoreSettingsResponse updateSettings(UpdateStoreSettingsRequest request);

    AdminStoreSettingsResponse updatePaymentMethods(UpdatePaymentMethodsRequest request);

    List<PaymentMethodOptionResponse> getPaymentMethodOptions();

    PaymentMethod resolveDefaultPaymentMethod();

    boolean isPaymentMethodEnabled(PaymentMethod method);

    BigDecimal getActiveExchangeRateKhr();
}
