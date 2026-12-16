package com.ma.backend.modules.promotion.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.modules.cart.repository.CartItemRepository;
import com.ma.backend.modules.promotion.dto.AppliedPromotionResult;
import com.ma.backend.modules.promotion.dto.request.PromotionRequest;
import com.ma.backend.modules.promotion.dto.request.ValidatePromotionRequest;
import com.ma.backend.modules.promotion.dto.response.PromotionResponse;
import com.ma.backend.modules.promotion.dto.response.PromotionValidationResponse;
import com.ma.backend.modules.promotion.entity.Promotion;
import com.ma.backend.modules.promotion.entity.PromotionUsage;
import com.ma.backend.modules.promotion.enums.DiscountType;
import com.ma.backend.modules.promotion.repository.PromotionRepository;
import com.ma.backend.modules.promotion.repository.PromotionUsageRepository;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.security.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PromotionServiceImplTest {

    @Mock
    private PromotionRepository promotionRepository;
    @Mock
    private PromotionUsageRepository promotionUsageRepository;
    @Mock
    private CartItemRepository cartItemRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CurrentUserService currentUserService;

    private PromotionServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PromotionServiceImpl(
                promotionRepository,
                promotionUsageRepository,
                cartItemRepository,
                userRepository,
                currentUserService
        );
    }

    @Test
    void createPromotionNormalizesCodeAndRejectsInvalidPercentage() {
        PromotionRequest validReq = PromotionRequest.builder()
                .code("  welcome20  ")
                .discountType(DiscountType.PERCENTAGE)
                .discountValue(new BigDecimal("20"))
                .minOrderAmount(new BigDecimal("50"))
                .maxDiscountAmount(new BigDecimal("25"))
                .maxUsage(100)
                .maxUsagePerUser(1)
                .build();

        when(promotionRepository.findByCodeIgnoreCase("WELCOME20")).thenReturn(Optional.empty());
        when(promotionRepository.save(any(Promotion.class))).thenAnswer(inv -> {
            Promotion p = inv.getArgument(0);
            p.setId(UUID.randomUUID());
            return p;
        });

        PromotionResponse created = service.createPromotion(validReq);
        assertEquals("WELCOME20", created.getCode());
        assertEquals(new BigDecimal("20.00"), created.getDiscountValue());

        PromotionRequest over100 = PromotionRequest.builder()
                .code("BAD")
                .discountType(DiscountType.PERCENTAGE)
                .discountValue(new BigDecimal("120"))
                .build();
        assertThrows(BadRequestException.class, () -> service.createPromotion(over100));
    }

    @Test
    void previewAndRedeemRespectPercentageCapMinOrderAndPerUserLimit() {
        UUID userId = UUID.randomUUID();
        UUID promoId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User user = activeUser(userId);

        Promotion promo = new Promotion();
        promo.setId(promoId);
        promo.setCode("ATELIER20");
        promo.setDiscountType(DiscountType.PERCENTAGE);
        promo.setDiscountValue(new BigDecimal("20.00"));
        promo.setMinOrderAmount(new BigDecimal("100.00"));
        promo.setMaxDiscountAmount(new BigDecimal("30.00"));
        promo.setMaxUsage(10);
        promo.setMaxUsagePerUser(1);
        promo.setTimesUsed(0);
        promo.setActive(true);

        when(promotionRepository.findByCodeIgnoreCase("ATELIER20")).thenReturn(Optional.of(promo));
        when(promotionUsageRepository.countByPromotionIdAndUserId(promoId, userId)).thenReturn(0L);

        // Subtotal below minOrderAmount fails
        assertThrows(BadRequestException.class,
                () -> service.previewPromotionForCheckout(userId, "atelier20", new BigDecimal("80.00")));

        // Subtotal $200 => 20% = $40, capped at $30.00
        AppliedPromotionResult preview = service.previewPromotionForCheckout(
                userId, "atelier20", new BigDecimal("200.00"));
        assertEquals(new BigDecimal("30.00"), preview.discountAmount());

        when(promotionRepository.findByCodeIgnoreCaseForUpdate("ATELIER20")).thenReturn(Optional.of(promo));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        AppliedPromotionResult redeemed = service.redeemPromotionForOrder(
                userId, orderId, "ATELIER20", new BigDecimal("200.00"));
        assertEquals(new BigDecimal("30.00"), redeemed.discountAmount());
        assertEquals(1, promo.getTimesUsed());
        verify(promotionUsageRepository).save(any(PromotionUsage.class));

        // Release decrements timesUsed and removes usage
        PromotionUsage usage = new PromotionUsage();
        usage.setId(UUID.randomUUID());
        usage.setPromotion(promo);
        usage.setUser(user);
        usage.setOrderId(orderId);
        when(promotionUsageRepository.findByOrderId(orderId)).thenReturn(List.of(usage));
        when(promotionRepository.findByIdForUpdate(promoId)).thenReturn(Optional.of(promo));

        service.releaseUsageForOrder(orderId);
        verify(promotionUsageRepository).delete(usage);
        assertEquals(0, promo.getTimesUsed());
    }

    @Test
    void validatePromotionReturnsReasonWhenUsageCapExhaustedAndDeleteBlocksUsedPromotion() {
        UUID userId = UUID.randomUUID();
        UUID promoId = UUID.randomUUID();
        User user = activeUser(userId);

        Promotion promo = new Promotion();
        promo.setId(promoId);
        promo.setCode("ONCE");
        promo.setDiscountType(DiscountType.FIXED_AMOUNT);
        promo.setDiscountValue(new BigDecimal("15.00"));
        promo.setMinOrderAmount(BigDecimal.ZERO);
        promo.setMaxUsage(5);
        promo.setMaxUsagePerUser(1);
        promo.setTimesUsed(1);
        promo.setActive(true);
        promo.setExpiresAt(Instant.now().plusSeconds(3600));

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(promotionRepository.findByCodeIgnoreCase("ONCE")).thenReturn(Optional.of(promo));
        when(promotionUsageRepository.countByPromotionIdAndUserId(promoId, userId)).thenReturn(1L);

        PromotionValidationResponse validation = service.validatePromotionForCurrentUser(
                new ValidatePromotionRequest("once", new BigDecimal("50.00"))
        );
        assertFalse(validation.isValid());
        assertTrue(validation.getMessage().contains("usage limit"));

        when(promotionRepository.findById(promoId)).thenReturn(Optional.of(promo));
        assertThrows(ConflictException.class, () -> service.deletePromotion(promoId));
    }

    private User activeUser(UUID userId) {
        User u = new User();
        u.setId(userId);
        u.setEmail("shopper@test.com");
        u.setRole(Role.ROLE_CUSTOMER);
        u.setActive(true);
        return u;
    }
}
