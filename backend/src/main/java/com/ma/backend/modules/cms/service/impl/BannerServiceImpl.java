package com.ma.backend.modules.cms.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.modules.cms.dto.request.BannerReorderRequest;
import com.ma.backend.modules.cms.dto.request.BannerRequest;
import com.ma.backend.modules.cms.dto.response.BannerResponse;
import com.ma.backend.modules.cms.entity.HomeBanner;
import com.ma.backend.modules.cms.repository.HomeBannerRepository;
import com.ma.backend.modules.cms.service.BannerService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class BannerServiceImpl implements BannerService {

    private final HomeBannerRepository homeBannerRepository;

    @Override
    @Transactional(readOnly = true)
    public List<BannerResponse> getActiveStorefrontBanners() {
        return homeBannerRepository.findActiveVisibleBanners(Instant.now()).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<BannerResponse> listAllBanners() {
        return homeBannerRepository.findAllByOrderByDisplayOrderAscIdAsc().stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public BannerResponse getBanner(UUID bannerId) {
        HomeBanner banner = homeBannerRepository.findById(bannerId)
                .orElseThrow(() -> new ResourceNotFoundException("Banner not found."));
        return toResponse(banner);
    }

    @Override
    @Transactional
    public BannerResponse createBanner(BannerRequest request) {
        validateScheduleWindow(request);
        HomeBanner banner = new HomeBanner();
        applyRequest(banner, request);
        HomeBanner saved = homeBannerRepository.save(banner);
        return toResponse(saved);
    }

    @Override
    @Transactional
    public BannerResponse updateBanner(UUID bannerId, BannerRequest request) {
        validateScheduleWindow(request);
        HomeBanner banner = homeBannerRepository.findById(bannerId)
                .orElseThrow(() -> new ResourceNotFoundException("Banner not found."));
        applyRequest(banner, request);
        HomeBanner saved = homeBannerRepository.save(banner);
        return toResponse(saved);
    }

    @Override
    @Transactional
    public void updateBannerStatus(UUID bannerId, boolean isActive) {
        HomeBanner banner = homeBannerRepository.findById(bannerId)
                .orElseThrow(() -> new ResourceNotFoundException("Banner not found."));
        banner.setActive(isActive);
        homeBannerRepository.save(banner);
    }

    @Override
    @Transactional
    public void reorderBanners(BannerReorderRequest request) {
        List<UUID> orderedIds = request.getOrderedIds();
        Set<UUID> unique = new HashSet<>(orderedIds);
        if (unique.size() != orderedIds.size()) {
            throw new BadRequestException("Banner reorder list contains duplicate IDs.");
        }

        List<HomeBanner> found = homeBannerRepository.findAllById(orderedIds);
        if (found.size() != orderedIds.size()) {
            throw new ResourceNotFoundException("One or more banner IDs were not found.");
        }

        Map<UUID, HomeBanner> byId = new HashMap<>(found.size());
        for (HomeBanner banner : found) {
            byId.put(banner.getId(), banner);
        }

        for (int index = 0; index < orderedIds.size(); index++) {
            HomeBanner banner = byId.get(orderedIds.get(index));
            banner.setDisplayOrder(index);
        }
        homeBannerRepository.saveAll(found);
    }

    @Override
    @Transactional
    public void deleteBanner(UUID bannerId) {
        HomeBanner banner = homeBannerRepository.findById(bannerId)
                .orElseThrow(() -> new ResourceNotFoundException("Banner not found."));
        homeBannerRepository.delete(banner);
    }

    private void validateScheduleWindow(BannerRequest request) {
        if (request.getStartsAt() != null && request.getExpiresAt() != null
                && !request.getStartsAt().isBefore(request.getExpiresAt())) {
            throw new BadRequestException("Banner startsAt must be before expiresAt.");
        }
    }

    private void applyRequest(HomeBanner banner, BannerRequest request) {
        banner.setTitle(request.getTitle().trim());
        banner.setSubtitle(trimToNull(request.getSubtitle()));
        banner.setImageUrl(request.getImageUrl().trim());
        banner.setLinkType(trimToNull(request.getLinkType()));
        banner.setLinkTarget(trimToNull(request.getLinkTarget()));
        banner.setDisplayOrder(request.getDisplayOrder() != null ? request.getDisplayOrder() : 0);
        banner.setActive(request.getIsActive() == null || request.getIsActive());
        banner.setStartsAt(request.getStartsAt());
        banner.setExpiresAt(request.getExpiresAt());
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private BannerResponse toResponse(HomeBanner banner) {
        return BannerResponse.builder()
                .id(banner.getId())
                .title(banner.getTitle())
                .subtitle(banner.getSubtitle())
                .imageUrl(banner.getImageUrl())
                .linkType(banner.getLinkType())
                .linkTarget(banner.getLinkTarget())
                .displayOrder(banner.getDisplayOrder())
                .isActive(banner.isActive())
                .startsAt(banner.getStartsAt())
                .expiresAt(banner.getExpiresAt())
                .build();
    }
}
