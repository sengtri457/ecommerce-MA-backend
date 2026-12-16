package com.ma.backend.modules.wishlist.service.impl;

import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductImage;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.catalog.repository.ProductRepository;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.modules.wishlist.dto.response.WishlistCheckResponse;
import com.ma.backend.modules.wishlist.dto.response.WishlistItemResponse;
import com.ma.backend.modules.wishlist.entity.WishlistItem;
import com.ma.backend.modules.wishlist.entity.WishlistItemId;
import com.ma.backend.modules.wishlist.repository.WishlistRepository;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WishlistServiceImplTest {

    @Mock
    private WishlistRepository wishlistRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CurrentUserService currentUserService;

    private WishlistServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new WishlistServiceImpl(wishlistRepository, productRepository, userRepository, currentUserService);
    }

    @Test
    void addToWishlistIsIdempotentAndMapsPrimaryImageAndStockFlag() {
        UUID userId = UUID.randomUUID();
        User user = activeUser(userId);
        Product product = activeProduct(101);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(productRepository.findProductDetail(101)).thenReturn(Optional.of(product));

        WishlistItem saved = new WishlistItem();
        saved.setId(new WishlistItemId(userId, 101));
        saved.setUser(user);
        saved.setProduct(product);
        saved.setCreatedAt(Instant.now());

        when(wishlistRepository.findByIdUserIdAndIdProductId(userId, 101)).thenReturn(Optional.empty());
        when(wishlistRepository.save(any(WishlistItem.class))).thenReturn(saved);

        WishlistItemResponse first = service.addToWishlist(101);
        assertEquals(101, first.getProductId());
        assertEquals("https://cdn.example.com/coat.webp", first.getPrimaryImageUrl());
        assertTrue(first.isInStock());
        assertEquals(1, first.getVariants().size());
        assertEquals("M", first.getVariants().getFirst().size());
        assertEquals("Noir", first.getVariants().getFirst().colorName());

        when(wishlistRepository.findByIdUserIdAndIdProductId(userId, 101)).thenReturn(Optional.of(saved));
        WishlistItemResponse second = service.addToWishlist(101);
        assertEquals(101, second.getProductId());
        verify(wishlistRepository, org.mockito.Mockito.times(1)).save(any(WishlistItem.class));
    }

    @Test
    void addToWishlistRejectsInactiveProduct() {
        UUID userId = UUID.randomUUID();
        User user = activeUser(userId);
        Product inactive = activeProduct(202);
        inactive.setIsActive(false);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(productRepository.findProductDetail(202)).thenReturn(Optional.of(inactive));

        assertThrows(ResourceNotFoundException.class, () -> service.addToWishlist(202));
        verify(wishlistRepository, never()).save(any());
    }

    @Test
    void checkAndRemoveDelegateToOwnedCompositeKey() {
        UUID userId = UUID.randomUUID();
        User user = activeUser(userId);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(wishlistRepository.existsByIdUserIdAndIdProductId(userId, 101)).thenReturn(true, false);

        WishlistCheckResponse present = service.checkWishlist(101);
        assertTrue(present.isInWishlist());

        service.removeFromWishlist(101);
        verify(wishlistRepository).deleteByIdUserIdAndIdProductId(userId, 101);

        WishlistCheckResponse absent = service.checkWishlist(101);
        assertFalse(absent.isInWishlist());
    }

    private User activeUser(UUID userId) {
        User u = new User();
        u.setId(userId);
        u.setEmail("shopper@test.com");
        u.setRole(Role.ROLE_CUSTOMER);
        u.setActive(true);
        return u;
    }

    private Product activeProduct(Integer id) {
        Product p = new Product();
        p.setId(id);
        p.setUuidId(UUID.randomUUID());
        p.setTitle("Cashmere Coat");
        p.setBrand("MA Atelier");
        p.setBasePrice(new BigDecimal("180.00"));
        p.setOriginalPrice(new BigDecimal("200.00"));
        p.setDiscountPercent(10);
        p.setRating(new BigDecimal("4.8"));
        p.setReviewCount(5);
        p.setIsActive(true);

        ProductImage img = new ProductImage();
        img.setImageUrl("https://cdn.example.com/coat.webp");
        p.setImages(List.of(img));

        ProductVariant variant = new ProductVariant();
        variant.setId(UUID.randomUUID());
        variant.setSku("COAT-M");
        variant.setColorName("Noir");
        variant.setColorHex("#111111");
        variant.setSize("M");
        variant.setStockQuantity(4);
        variant.setIsActive(true);

        ProductVariant deletedVariant = new ProductVariant();
        deletedVariant.setId(UUID.randomUUID());
        deletedVariant.setSku("COAT-OLD");
        deletedVariant.setSize("L");
        deletedVariant.setStockQuantity(9);
        deletedVariant.setIsActive(false);

        p.setVariants(List.of(variant, deletedVariant));
        return p;
    }
}
