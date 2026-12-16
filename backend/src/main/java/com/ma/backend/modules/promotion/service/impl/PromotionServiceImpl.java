package com.ma.backend.modules.promotion.service.impl;

import com.ma.backend.common.exception.ApiException;
import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.cart.entity.CartItem;
import com.ma.backend.modules.cart.repository.CartItemRepository;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.promotion.dto.AppliedPromotionResult;
import com.ma.backend.modules.promotion.dto.request.AdminPromotionFilterRequest;
import com.ma.backend.modules.promotion.dto.request.PromotionRequest;
import com.ma.backend.modules.promotion.dto.request.ValidatePromotionRequest;
import com.ma.backend.modules.promotion.dto.response.PromotionResponse;
import com.ma.backend.modules.promotion.dto.response.PromotionValidationResponse;
import com.ma.backend.modules.promotion.entity.Promotion;
import com.ma.backend.modules.promotion.entity.PromotionUsage;
import com.ma.backend.modules.promotion.enums.DiscountType;
import com.ma.backend.modules.promotion.repository.PromotionRepository;
import com.ma.backend.modules.promotion.repository.PromotionUsageRepository;
import com.ma.backend.modules.promotion.service.PromotionService;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.security.service.CurrentUserService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PromotionServiceImpl implements PromotionService {

    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100.00");

    private final PromotionRepository promotionRepository;
    private final PromotionUsageRepository promotionUsageRepository;
    private final CartItemRepository cartItemRepository;
    private final UserRepository userRepository;
    private final CurrentUserService currentUserService;

    @Override
    @Transactional(readOnly = true)
    public Page<PromotionResponse> listPromotions(AdminPromotionFilterRequest filter, Pageable pageable) {
        Specification<Promotion> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter != null) {
                if (StringUtils.hasText(filter.getCode())) {
                    String pattern = "%" + filter.getCode().trim().toLowerCase(Locale.ROOT) + "%";
                    predicates.add(cb.like(cb.lower(root.get("code")), pattern));
                }
                if (filter.getIsActive() != null) {
                    predicates.add(cb.equal(root.get("isActive"), filter.getIsActive()));
                }
                if (filter.getDiscountType() != null) {
                    predicates.add(cb.equal(root.get("discountType"), filter.getDiscountType()));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return promotionRepository.findAll(spec, pageable).map(this::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public PromotionResponse getPromotion(UUID promotionId) {
        Promotion promotion = promotionRepository.findById(promotionId)
                .orElseThrow(() -> new ResourceNotFoundException("Promotion not found."));
        return toResponse(promotion);
    }

    @Override
    @Transactional
    public PromotionResponse createPromotion(PromotionRequest request) {
        String normalizedCode = normalizeCode(request.getCode());
        validatePromotionDefinition(request);
        if (promotionRepository.findByCodeIgnoreCase(normalizedCode).isPresent()) {
            throw new ConflictException("Promotion code already exists: " + normalizedCode);
        }

        Promotion promotion = new Promotion();
        applyRequest(promotion, request, normalizedCode);
        Promotion saved = promotionRepository.save(promotion);
        return toResponse(saved);
    }

    @Override
    @Transactional
    public PromotionResponse updatePromotion(UUID promotionId, PromotionRequest request) {
        Promotion promotion = promotionRepository.findById(promotionId)
                .orElseThrow(() -> new ResourceNotFoundException("Promotion not found."));
        String normalizedCode = normalizeCode(request.getCode());
        validatePromotionDefinition(request);

        promotionRepository.findByCodeIgnoreCase(normalizedCode)
                .filter(existing -> !existing.getId().equals(promotionId))
                .ifPresent(existing -> {
                    throw new ConflictException("Promotion code already exists: " + normalizedCode);
                });

        applyRequest(promotion, request, normalizedCode);
        Promotion saved = promotionRepository.save(promotion);
        return toResponse(saved);
    }

    @Override
    @Transactional
    public void updatePromotionStatus(UUID promotionId, boolean isActive) {
        Promotion promotion = promotionRepository.findById(promotionId)
                .orElseThrow(() -> new ResourceNotFoundException("Promotion not found."));
        promotion.setActive(isActive);
        promotionRepository.save(promotion);
    }

    @Override
    @Transactional
    public void deletePromotion(UUID promotionId) {
        Promotion promotion = promotionRepository.findById(promotionId)
                .orElseThrow(() -> new ResourceNotFoundException("Promotion not found."));
        if ((promotion.getTimesUsed() != null && promotion.getTimesUsed() > 0)
                || promotionUsageRepository.countByPromotionId(promotionId) > 0) {
            throw new ConflictException(
                    "Promotion has existing order usage history; deactivate it instead of deleting."
            );
        }
        promotionRepository.delete(promotion);
    }

    @Override
    @Transactional(readOnly = true)
    public PromotionValidationResponse validatePromotionForCurrentUser(ValidatePromotionRequest request) {
        User user = loadActiveCurrentUser();
        String normalizedCode = normalizeCode(request.getCode());
        BigDecimal evaluatedSubtotal = request.getSubtotal() != null
                ? request.getSubtotal().setScale(2, RoundingMode.HALF_UP)
                : computeSelectedCartSubtotal(user.getId());

        Promotion promotion = promotionRepository.findByCodeIgnoreCase(normalizedCode).orElse(null);
        if (promotion == null) {
            return PromotionValidationResponse.builder()
                    .code(normalizedCode)
                    .valid(false)
                    .evaluatedSubtotal(evaluatedSubtotal)
                    .discountAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                    .message("Promotion code does not exist.")
                    .build();
        }

        try {
            BigDecimal discount = evaluateEligibilityAndComputeDiscount(promotion, user.getId(), evaluatedSubtotal);
            return PromotionValidationResponse.builder()
                    .promotionId(promotion.getId())
                    .code(promotion.getCode())
                    .valid(true)
                    .discountType(promotion.getDiscountType())
                    .discountValue(promotion.getDiscountValue())
                    .evaluatedSubtotal(evaluatedSubtotal)
                    .discountAmount(discount)
                    .message("Promotion is valid.")
                    .build();
        } catch (ApiException ex) {
            return PromotionValidationResponse.builder()
                    .promotionId(promotion.getId())
                    .code(promotion.getCode())
                    .valid(false)
                    .discountType(promotion.getDiscountType())
                    .discountValue(promotion.getDiscountValue())
                    .evaluatedSubtotal(evaluatedSubtotal)
                    .discountAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                    .message(ex.getMessage())
                    .build();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public AppliedPromotionResult previewPromotionForCheckout(UUID userId, String rawCode, BigDecimal subtotal) {
        String normalizedCode = normalizeCode(rawCode);
        Promotion promotion = promotionRepository.findByCodeIgnoreCase(normalizedCode)
                .orElseThrow(() -> new BadRequestException("Invalid promotion code: " + normalizedCode));

        BigDecimal discount = evaluateEligibilityAndComputeDiscount(promotion, userId, subtotal);
        return new AppliedPromotionResult(promotion.getId(), promotion.getCode(), discount);
    }

    @Override
    @Transactional
    public AppliedPromotionResult redeemPromotionForOrder(UUID userId, UUID orderId, String rawCode, BigDecimal subtotal) {
        String normalizedCode = normalizeCode(rawCode);
        Promotion promotion = promotionRepository.findByCodeIgnoreCaseForUpdate(normalizedCode)
                .orElseThrow(() -> new BadRequestException("Invalid promotion code: " + normalizedCode));

        BigDecimal discount = evaluateEligibilityAndComputeDiscount(promotion, userId, subtotal);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        promotion.setTimesUsed((promotion.getTimesUsed() != null ? promotion.getTimesUsed() : 0) + 1);
        promotionRepository.save(promotion);

        PromotionUsage usage = new PromotionUsage();
        usage.setPromotion(promotion);
        usage.setUser(user);
        usage.setOrderId(orderId);
        promotionUsageRepository.save(usage);

        return new AppliedPromotionResult(promotion.getId(), promotion.getCode(), discount);
    }

    @Override
    @Transactional
    public void releaseUsageForOrder(UUID orderId) {
        List<PromotionUsage> usages = promotionUsageRepository.findByOrderId(orderId);
        if (usages.isEmpty()) {
            return;
        }
        for (PromotionUsage usage : usages) {
            UUID promotionId = usage.getPromotion().getId();
            promotionUsageRepository.delete(usage);
            promotionRepository.findByIdForUpdate(promotionId).ifPresent(promotion -> {
                int currentUsed = promotion.getTimesUsed() != null ? promotion.getTimesUsed() : 0;
                promotion.setTimesUsed(Math.max(0, currentUsed - 1));
                promotionRepository.save(promotion);
            });
        }
    }

    @Override
    @Transactional(readOnly = true)
    public String resolveCodeById(UUID promotionId) {
        if (promotionId == null) {
            return null;
        }
        return promotionRepository.findById(promotionId).map(Promotion::getCode).orElse(null);
    }

    private BigDecimal evaluateEligibilityAndComputeDiscount(Promotion promotion, UUID userId, BigDecimal subtotal) {
        if (!promotion.isActive()) {
            throw new BadRequestException("Promotion code is inactive.");
        }

        Instant now = Instant.now();
        if (promotion.getStartsAt() != null && now.isBefore(promotion.getStartsAt())) {
            throw new BadRequestException("Promotion code is not yet active.");
        }
        if (promotion.getExpiresAt() != null && !now.isBefore(promotion.getExpiresAt())) {
            throw new BadRequestException("Promotion code has expired.");
        }

        BigDecimal normalizedSubtotal = subtotal.setScale(2, RoundingMode.HALF_UP);
        BigDecimal minOrder = promotion.getMinOrderAmount() != null
                ? promotion.getMinOrderAmount()
                : BigDecimal.ZERO;
        if (normalizedSubtotal.compareTo(minOrder) < 0) {
            throw new BadRequestException("Minimum order amount for this promotion is $" + minOrder.setScale(2, RoundingMode.HALF_UP) + ".");
        }

        int timesUsed = promotion.getTimesUsed() != null ? promotion.getTimesUsed() : 0;
        if (promotion.getMaxUsage() != null && timesUsed >= promotion.getMaxUsage()) {
            throw new ConflictException("Promotion code usage limit has been reached.");
        }

        int maxPerUser = promotion.getMaxUsagePerUser() != null ? promotion.getMaxUsagePerUser() : 1;
        long userUsages = promotionUsageRepository.countByPromotionIdAndUserId(promotion.getId(), userId);
        if (userUsages >= maxPerUser) {
            throw new ConflictException("You have reached the usage limit for this promotion code.");
        }

        BigDecimal rawDiscount;
        if (promotion.getDiscountType() == DiscountType.PERCENTAGE) {
            rawDiscount = normalizedSubtotal
                    .multiply(promotion.getDiscountValue())
                    .divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP);
            if (promotion.getMaxDiscountAmount() != null
                    && rawDiscount.compareTo(promotion.getMaxDiscountAmount()) > 0) {
                rawDiscount = promotion.getMaxDiscountAmount().setScale(2, RoundingMode.HALF_UP);
            }
        } else {
            rawDiscount = promotion.getDiscountValue().setScale(2, RoundingMode.HALF_UP);
        }

        return rawDiscount.min(normalizedSubtotal).setScale(2, RoundingMode.HALF_UP);
    }

    private void validatePromotionDefinition(PromotionRequest request) {
        if (request.getDiscountType() == DiscountType.PERCENTAGE
                && request.getDiscountValue().compareTo(ONE_HUNDRED) > 0) {
            throw new BadRequestException("Percentage discount value must not exceed 100.");
        }
        if (request.getStartsAt() != null && request.getExpiresAt() != null
                && !request.getStartsAt().isBefore(request.getExpiresAt())) {
            throw new BadRequestException("Promotion startsAt must be before expiresAt.");
        }
    }

    private void applyRequest(Promotion promotion, PromotionRequest request, String normalizedCode) {
        promotion.setCode(normalizedCode);
        promotion.setDiscountType(request.getDiscountType());
        promotion.setDiscountValue(request.getDiscountValue().setScale(2, RoundingMode.HALF_UP));
        promotion.setMinOrderAmount(
                request.getMinOrderAmount() != null
                        ? request.getMinOrderAmount().setScale(2, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
        );
        promotion.setMaxDiscountAmount(
                request.getMaxDiscountAmount() != null
                        ? request.getMaxDiscountAmount().setScale(2, RoundingMode.HALF_UP)
                        : null
        );
        promotion.setMaxUsage(request.getMaxUsage());
        promotion.setMaxUsagePerUser(request.getMaxUsagePerUser() != null ? request.getMaxUsagePerUser() : 1);
        promotion.setStartsAt(request.getStartsAt());
        promotion.setExpiresAt(request.getExpiresAt());
        promotion.setActive(request.getIsActive() == null || request.getIsActive());
    }

    private BigDecimal computeSelectedCartSubtotal(UUID userId) {
        List<CartItem> selected = cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .filter(CartItem::isSelected)
                .toList();
        if (selected.isEmpty()) {
            throw new BadRequestException("Subtotal or at least one selected cart item is required to validate promotion.");
        }
        BigDecimal subtotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        for (CartItem item : selected) {
            ProductVariant variant = item.getVariant();
            Product product = variant.getProduct();
            BigDecimal unitPrice = (variant.getPriceOverride() != null
                    ? variant.getPriceOverride()
                    : product.getBasePrice()).setScale(2, RoundingMode.HALF_UP);
            subtotal = subtotal.add(unitPrice.multiply(BigDecimal.valueOf(item.getQuantity())));
        }
        return subtotal.setScale(2, RoundingMode.HALF_UP);
    }

    private User loadActiveCurrentUser() {
        UUID userId = currentUserService.getUserId();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        if (!user.isActive()) {
            throw new UnauthorizedException("User account is inactive.");
        }
        return user;
    }

    private String normalizeCode(String rawCode) {
        if (!StringUtils.hasText(rawCode)) {
            throw new BadRequestException("Promotion code is required.");
        }
        return rawCode.trim().toUpperCase(Locale.ROOT);
    }

    private PromotionResponse toResponse(Promotion promotion) {
        return PromotionResponse.builder()
                .id(promotion.getId())
                .code(promotion.getCode())
                .discountType(promotion.getDiscountType())
                .discountValue(promotion.getDiscountValue())
                .minOrderAmount(promotion.getMinOrderAmount())
                .maxDiscountAmount(promotion.getMaxDiscountAmount())
                .maxUsage(promotion.getMaxUsage())
                .maxUsagePerUser(promotion.getMaxUsagePerUser())
                .timesUsed(promotion.getTimesUsed())
                .startsAt(promotion.getStartsAt())
                .expiresAt(promotion.getExpiresAt())
                .isActive(promotion.isActive())
                .build();
    }
}
