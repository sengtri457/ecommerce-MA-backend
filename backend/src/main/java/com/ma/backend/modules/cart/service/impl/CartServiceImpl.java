package com.ma.backend.modules.cart.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.config.ShippingPolicyProperties;
import com.ma.backend.modules.cart.dto.request.AddCartItemRequest;
import com.ma.backend.modules.cart.dto.request.UpdateCartItemRequest;
import com.ma.backend.modules.cart.dto.response.CartItemResponse;
import com.ma.backend.modules.cart.dto.response.CartResponse;
import com.ma.backend.modules.cart.entity.CartItem;
import com.ma.backend.modules.cart.repository.CartItemRepository;
import com.ma.backend.modules.cart.service.CartService;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductImage;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.catalog.repository.ProductVariantRepository;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.modules.wishlist.service.WishlistService;
import com.ma.backend.security.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CartServiceImpl implements CartService {

    private static final String DEFAULT_CURRENCY = "USD";
    private static final String PRICING_NOTE =
            "Display prices only; authoritative prices and inventory availability are recalculated at checkout.";

    private final CartItemRepository cartItemRepository;
    private final ProductVariantRepository productVariantRepository;
    private final UserRepository userRepository;
    private final CurrentUserService currentUserService;
    private final WishlistService wishlistService;
    private final ShippingPolicyProperties shippingPolicyProperties;

    @Override
    @Transactional(readOnly = true)
    public CartResponse getCurrentCart() {
        UUID userId = currentUserService.getUserId();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        verifyActive(user);
        return buildCartResponse(userId);
    }

    @Override
    @Transactional
    public CartResponse addItem(AddCartItemRequest request) {
        if (request == null || request.getVariantId() == null || request.getQuantity() == null || request.getQuantity() < 1) {
            throw new BadRequestException("Variant ID and a positive quantity are required.");
        }

        UUID userId = currentUserService.getUserId();
        // Serialize concurrent cart mutations per user to prevent lost quantity updates.
        User user = lockActiveUser(userId);

        ProductVariant variant = productVariantRepository.findByIdAndDeletedAtIsNull(request.getVariantId())
                .orElseThrow(() -> new ResourceNotFoundException("Product variant not found."));
        ensureVariantAvailable(variant);

        CartItem item = cartItemRepository.findByUserIdAndVariantId(userId, variant.getId())
                .orElseGet(() -> {
                    CartItem created = new CartItem();
                    created.setUser(user);
                    created.setVariant(variant);
                    created.setQuantity(0);
                    created.setSelected(true);
                    return created;
                });

        int mergedQuantity = item.getQuantity() + request.getQuantity();
        if (mergedQuantity > variant.getStockQuantity()) {
            throw new ConflictException("Requested quantity exceeds available stock.");
        }

        item.setQuantity(mergedQuantity);
        cartItemRepository.save(item);
        return buildCartResponse(userId);
    }

    @Override
    @Transactional
    public CartResponse updateItem(UUID cartItemId, UpdateCartItemRequest request) {
        if (request == null || (request.getQuantity() == null && request.getSelected() == null)) {
            throw new BadRequestException("At least one of quantity or selected must be provided.");
        }

        UUID userId = currentUserService.getUserId();
        lockActiveUser(userId);

        CartItem item = cartItemRepository.findByIdAndUserId(cartItemId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Cart item not found."));

        if (request.getQuantity() != null) {
            if (request.getQuantity() < 1) {
                throw new BadRequestException("Quantity must be at least 1.");
            }
            ProductVariant variant = item.getVariant();
            ensureVariantAvailable(variant);
            if (request.getQuantity() > variant.getStockQuantity()) {
                throw new ConflictException("Requested quantity exceeds available stock.");
            }
            item.setQuantity(request.getQuantity());
        }

        if (request.getSelected() != null) {
            item.setSelected(request.getSelected());
        }

        cartItemRepository.save(item);
        return buildCartResponse(userId);
    }

    @Override
    @Transactional
    public CartResponse selectAllItems(boolean selected) {
        UUID userId = currentUserService.getUserId();
        lockActiveUser(userId);

        List<CartItem> items = cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId);
        if (!items.isEmpty()) {
            for (CartItem item : items) {
                item.setSelected(selected);
            }
            cartItemRepository.saveAll(items);
        }
        return buildCartResponse(userId);
    }

    @Override
    @Transactional
    public CartResponse moveItemToWishlist(UUID cartItemId) {
        UUID userId = currentUserService.getUserId();
        lockActiveUser(userId);

        CartItem item = cartItemRepository.findByIdAndUserId(cartItemId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Cart item not found."));

        ProductVariant variant = item.getVariant();
        Product product = variant != null ? variant.getProduct() : null;
        if (product == null || product.getId() == null) {
            throw new ResourceNotFoundException("Product not found.");
        }

        // Add to wishlist before deleting the cart row so unavailable/deleted products roll back intact.
        wishlistService.addToWishlist(product.getId());
        cartItemRepository.delete(item);
        return buildCartResponse(userId);
    }

    @Override
    @Transactional
    public CartResponse removeItem(UUID cartItemId) {
        UUID userId = currentUserService.getUserId();
        lockActiveUser(userId);

        CartItem item = cartItemRepository.findByIdAndUserId(cartItemId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Cart item not found."));
        cartItemRepository.delete(item);
        return buildCartResponse(userId);
    }

    @Override
    @Transactional
    public void clearCart() {
        UUID userId = currentUserService.getUserId();
        lockActiveUser(userId);
        cartItemRepository.deleteByUserId(userId);
    }

    private User lockActiveUser(UUID userId) {
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        verifyActive(user);
        return user;
    }

    private void verifyActive(User user) {
        if (!user.isActive()) {
            throw new UnauthorizedException("User account is inactive.");
        }
    }

    private void ensureVariantAvailable(ProductVariant variant) {
        Product product = variant.getProduct();
        if (!Boolean.TRUE.equals(variant.getIsActive())
                || variant.getDeletedAt() != null
                || product == null
                || !Boolean.TRUE.equals(product.getIsActive())
                || product.getDeletedAt() != null) {
            throw new BadRequestException("Selected product variant is unavailable.");
        }
    }

    private CartResponse buildCartResponse(UUID userId) {
        List<CartItem> entities = cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId);
        List<CartItemResponse> itemResponses = entities.stream()
                .map(this::toResponse)
                .toList();

        int totalQuantity = itemResponses.stream()
                .mapToInt(CartItemResponse::getQuantity)
                .sum();
        int selectedQuantity = itemResponses.stream()
                .filter(CartItemResponse::isSelected)
                .mapToInt(CartItemResponse::getQuantity)
                .sum();
        BigDecimal estimatedSubtotal = itemResponses.stream()
                .filter(item -> item.isSelected() && item.isAvailable())
                .map(CartItemResponse::getLineTotal)
                .reduce(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), BigDecimal::add);
        BigDecimal estimatedShippingFee = shippingPolicyProperties.calculateShippingFee(estimatedSubtotal);
        BigDecimal freeShippingThreshold = shippingPolicyProperties.resolvedFreeThreshold();
        BigDecimal estimatedTotal = estimatedSubtotal.add(estimatedShippingFee).setScale(2, RoundingMode.HALF_UP);

        return CartResponse.builder()
                .items(itemResponses)
                .totalLineItems(itemResponses.size())
                .totalQuantity(totalQuantity)
                .selectedQuantity(selectedQuantity)
                .estimatedSubtotal(estimatedSubtotal)
                .estimatedShippingFee(estimatedShippingFee)
                .freeShippingThreshold(freeShippingThreshold)
                .estimatedTotal(estimatedTotal)
                .currency(DEFAULT_CURRENCY)
                .pricingNote(PRICING_NOTE)
                .build();
    }

    private CartItemResponse toResponse(CartItem item) {
        ProductVariant variant = item.getVariant();
        Product product = variant.getProduct();

        BigDecimal unitPrice = (variant.getPriceOverride() != null
                ? variant.getPriceOverride()
                : product.getBasePrice()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal originalPrice = (product.getOriginalPrice() != null
                ? product.getOriginalPrice()
                : unitPrice).setScale(2, RoundingMode.HALF_UP);
        BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(item.getQuantity()))
                .setScale(2, RoundingMode.HALF_UP);

        int stock = variant.getStockQuantity() != null ? variant.getStockQuantity() : 0;
        boolean available = Boolean.TRUE.equals(variant.getIsActive())
                && variant.getDeletedAt() == null
                && Boolean.TRUE.equals(product.getIsActive())
                && product.getDeletedAt() == null
                && stock >= item.getQuantity();

        String primaryImageUrl = (product.getImages() == null || product.getImages().isEmpty())
                ? null
                : product.getImages().stream()
                .findFirst()
                .map(ProductImage::getImageUrl)
                .orElse(null);

        return CartItemResponse.builder()
                .id(item.getId())
                .variantId(variant.getId())
                .productId(product.getId())
                .productUuid(product.getUuidId())
                .sku(variant.getSku())
                .title(product.getTitle())
                .brand(product.getBrand())
                .colorName(variant.getColorName())
                .colorHex(variant.getColorHex())
                .size(variant.getSize())
                .imageUrl(primaryImageUrl)
                .displayUnitPrice(unitPrice)
                .originalPrice(originalPrice)
                .lineTotal(lineTotal)
                .quantity(item.getQuantity())
                .availableStock(stock)
                .available(available)
                .selected(item.isSelected())
                .createdAt(item.getCreatedAt())
                .updatedAt(item.getUpdatedAt())
                .build();
    }
}
