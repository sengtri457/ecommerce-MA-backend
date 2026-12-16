package com.ma.backend.modules.cms.service;

import com.ma.backend.modules.cms.dto.request.UpdateStoreSettingsRequest;
import com.ma.backend.modules.cms.dto.response.AdminStoreSettingsResponse;
import com.ma.backend.modules.cms.dto.response.PublicStoreSettingsResponse;

import java.math.BigDecimal;

public interface StoreSettingsService {

    PublicStoreSettingsResponse getPublicSettings();

    AdminStoreSettingsResponse getAdminSettings();

    AdminStoreSettingsResponse updateSettings(UpdateStoreSettingsRequest request);

    BigDecimal getActiveExchangeRateKhr();
}
