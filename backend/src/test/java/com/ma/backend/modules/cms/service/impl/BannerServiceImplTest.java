package com.ma.backend.modules.cms.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.modules.cms.dto.request.BannerReorderRequest;
import com.ma.backend.modules.cms.dto.request.BannerRequest;
import com.ma.backend.modules.cms.dto.response.BannerResponse;
import com.ma.backend.modules.cms.entity.HomeBanner;
import com.ma.backend.modules.cms.repository.HomeBannerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BannerServiceImplTest {

    @Mock
    private HomeBannerRepository homeBannerRepository;

    private BannerServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new BannerServiceImpl(homeBannerRepository);
    }

    @Test
    void createBannerValidatesScheduleAndSavesNormalizedFields() {
        Instant startsAt = Instant.now().minusSeconds(60);
        Instant expiresAt = Instant.now().plusSeconds(3600);
        BannerRequest req = BannerRequest.builder()
                .title("  Winter Capsule  ")
                .imageUrl("https://cdn.example.com/winter.jpg")
                .displayOrder(2)
                .isActive(true)
                .startsAt(startsAt)
                .expiresAt(expiresAt)
                .build();

        when(homeBannerRepository.save(any(HomeBanner.class))).thenAnswer(inv -> {
            HomeBanner b = inv.getArgument(0);
            b.setId(UUID.randomUUID());
            return b;
        });

        BannerResponse created = service.createBanner(req);
        assertEquals("Winter Capsule", created.getTitle());
        assertEquals(2, created.getDisplayOrder());

        BannerRequest invalidWindow = BannerRequest.builder()
                .title("Invalid")
                .imageUrl("https://cdn.example.com/a.jpg")
                .startsAt(expiresAt)
                .expiresAt(startsAt)
                .build();
        assertThrows(BadRequestException.class, () -> service.createBanner(invalidWindow));
    }

    @Test
    void reorderBannersAssignsSequentialDisplayOrderAndRejectsDuplicates() {
        UUID b1Id = UUID.randomUUID();
        UUID b2Id = UUID.randomUUID();
        HomeBanner b1 = new HomeBanner();
        b1.setId(b1Id);
        b1.setDisplayOrder(5);
        HomeBanner b2 = new HomeBanner();
        b2.setId(b2Id);
        b2.setDisplayOrder(1);

        assertThrows(BadRequestException.class,
                () -> service.reorderBanners(new BannerReorderRequest(List.of(b1Id, b1Id))));

        when(homeBannerRepository.findAllById(List.of(b1Id, b2Id))).thenReturn(List.of(b1, b2));
        service.reorderBanners(new BannerReorderRequest(List.of(b1Id, b2Id)));
        assertEquals(0, b1.getDisplayOrder());
        assertEquals(1, b2.getDisplayOrder());
        verify(homeBannerRepository).saveAll(List.of(b1, b2));

        UUID missingId = UUID.randomUUID();
        when(homeBannerRepository.findAllById(List.of(b1Id, missingId))).thenReturn(List.of(b1));
        assertThrows(ResourceNotFoundException.class,
                () -> service.reorderBanners(new BannerReorderRequest(List.of(b1Id, missingId))));
    }

    @Test
    void updateStatusUpdatesVisibilityFlag() {
        UUID id = UUID.randomUUID();
        HomeBanner b = new HomeBanner();
        b.setId(id);
        b.setActive(true);
        when(homeBannerRepository.findById(id)).thenReturn(Optional.of(b));

        service.updateBannerStatus(id, false);
        assertEquals(false, b.isActive());
        verify(homeBannerRepository).save(b);
    }
}
