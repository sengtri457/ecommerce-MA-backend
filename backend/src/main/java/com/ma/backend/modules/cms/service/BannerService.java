package com.ma.backend.modules.cms.service;

import com.ma.backend.modules.cms.dto.request.BannerReorderRequest;
import com.ma.backend.modules.cms.dto.request.BannerRequest;
import com.ma.backend.modules.cms.dto.response.BannerResponse;

import java.util.List;
import java.util.UUID;

public interface BannerService {

    List<BannerResponse> getActiveStorefrontBanners();

    List<BannerResponse> listAllBanners();

    BannerResponse getBanner(UUID bannerId);

    BannerResponse createBanner(BannerRequest request);

    BannerResponse updateBanner(UUID bannerId, BannerRequest request);

    void updateBannerStatus(UUID bannerId, boolean isActive);

    void reorderBanners(BannerReorderRequest request);

    void deleteBanner(UUID bannerId);
}
