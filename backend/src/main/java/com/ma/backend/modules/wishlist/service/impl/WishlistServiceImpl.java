package com.ma.backend.modules.wishlist.service.impl;

import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.catalog.dto.response.ProductVariantResponse;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductImage;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.catalog.repository.ProductRepository;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.modules.wishlist.dto.response.WishlistCheckResponse;
import com.ma.backend.modules.wishlist.dto.response.WishlistItemResponse;
import com.ma.backend.modules.wishlist.entity.WishlistItem;
import com.ma.backend.modules.wishlist.entity.WishlistItemId;
import com.ma.backend.modules.wishlist.repository.WishlistRepository;
import com.ma.backend.modules.wishlist.service.WishlistService;
import com.ma.backend.security.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WishlistServiceImpl implements WishlistService {

    private final WishlistRepository wishlistRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final CurrentUserService currentUserService;

    @Override
    @Transactional(readOnly = true)
    public Page<WishlistItemResponse> getWishlist(Pageable pageable) {
        User user = loadActiveCurrentUser();
        return wishlistRepository.findActiveByUserId(user.getId(), pageable)
                .map(this::toResponse);
    }

    @Override
    @Transactional
    public WishlistItemResponse addToWishlist(Integer productId) {
        User user = loadActiveCurrentUser();
        Product product = loadActiveProduct(productId);

        Optional<WishlistItem> existing = wishlistRepository.findByIdUserIdAndIdProductId(user.getId(), productId);
        if (existing.isPresent()) {
            return toResponse(existing.get());
        }

        WishlistItem item = new WishlistItem();
        item.setId(new WishlistItemId(user.getId(), product.getId()));
        item.setUser(user);
        item.setProduct(product);
        WishlistItem saved = wishlistRepository.save(item);
        return toResponse(saved);
    }

    @Override
    @Transactional
    public void removeFromWishlist(Integer productId) {
        User user = loadActiveCurrentUser();
        wishlistRepository.deleteByIdUserIdAndIdProductId(user.getId(), productId);
    }

    @Override
    @Transactional(readOnly = true)
    public WishlistCheckResponse checkWishlist(Integer productId) {
        User user = loadActiveCurrentUser();
        boolean exists = wishlistRepository.existsByIdUserIdAndIdProductId(user.getId(), productId);
        return WishlistCheckResponse.builder()
                .productId(productId)
                .inWishlist(exists)
                .build();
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

    private Product loadActiveProduct(Integer productId) {
        Product product = productRepository.findProductDetail(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found."));
        if (!Boolean.TRUE.equals(product.getIsActive()) || product.getDeletedAt() != null) {
            throw new ResourceNotFoundException("Product not found.");
        }
        return product;
    }

    private WishlistItemResponse toResponse(WishlistItem item) {
        Product product = item.getProduct();
        String primaryImageUrl = product.getImages() == null ? null
                : product.getImages().stream().findFirst().map(ProductImage::getImageUrl).orElse(null);
        List<ProductVariantResponse> activeVariants = product.getVariants() == null
                ? List.of()
                : product.getVariants().stream()
                        .filter(v -> Boolean.TRUE.equals(v.getIsActive()) && v.getDeletedAt() == null)
                        .map(this::toVariantResponse)
                        .toList();
        boolean inStock = activeVariants.stream()
                .anyMatch(v -> v.stockQuantity() != null && v.stockQuantity() > 0);

        return WishlistItemResponse.builder()
                .productId(product.getId())
                .productUuid(product.getUuidId())
                .title(product.getTitle())
                .brand(product.getBrand())
                .basePrice(product.getBasePrice())
                .originalPrice(product.getOriginalPrice())
                .discountPercent(product.getDiscountPercent())
                .rating(product.getRating())
                .reviewCount(product.getReviewCount())
                .primaryImageUrl(primaryImageUrl)
                .inStock(inStock)
                .variants(activeVariants)
                .addedAt(item.getCreatedAt())
                .build();
    }

    private ProductVariantResponse toVariantResponse(ProductVariant v) {
        return new ProductVariantResponse(
                v.getId(),
                v.getSku(),
                v.getColorName(),
                v.getColorHex(),
                v.getSize(),
                v.getStockQuantity(),
                v.getPriceOverride(),
                v.getCreatedAt()
        );
    }
}
