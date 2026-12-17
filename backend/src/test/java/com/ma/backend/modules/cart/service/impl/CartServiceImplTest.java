package com.ma.backend.modules.cart.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.config.ShippingPolicyProperties;
import com.ma.backend.modules.cart.dto.request.AddCartItemRequest;
import com.ma.backend.modules.cart.dto.request.UpdateCartItemRequest;
import com.ma.backend.modules.cart.dto.response.CartResponse;
import com.ma.backend.modules.cart.entity.CartItem;
import com.ma.backend.modules.cart.repository.CartItemRepository;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductImage;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.catalog.repository.ProductVariantRepository;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.modules.wishlist.service.WishlistService;
import com.ma.backend.security.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartServiceImplTest {

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private ProductVariantRepository productVariantRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CurrentUserService currentUserService;

    @Mock
    private WishlistService wishlistService;

    private ShippingPolicyProperties shippingPolicyProperties;
    private CartServiceImpl cartService;

    @BeforeEach
    void setUp() {
        shippingPolicyProperties = new ShippingPolicyProperties();
        cartService = new CartServiceImpl(
                cartItemRepository,
                productVariantRepository,
                userRepository,
                currentUserService,
                wishlistService,
                shippingPolicyProperties
        );
    }

    @Test
    void addItemUsesUserLockMergesDuplicateVariantAndComputesDisplayPrices() {
        UUID userId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        User user = activeUser(userId);

        Product product = activeProduct(10, new BigDecimal("120.00"));
        ProductVariant variant = activeVariant(variantId, product, 10, new BigDecimal("99.50"));

        CartItem existing = new CartItem();
        existing.setId(itemId);
        existing.setUser(user);
        existing.setVariant(variant);
        existing.setQuantity(2);
        existing.setSelected(true);

        AddCartItemRequest request = new AddCartItemRequest();
        request.setVariantId(variantId);
        request.setQuantity(3);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(productVariantRepository.findByIdAndDeletedAtIsNull(variantId)).thenReturn(Optional.of(variant));
        when(cartItemRepository.findByUserIdAndVariantId(userId, variantId)).thenReturn(Optional.of(existing));
        when(cartItemRepository.save(any(CartItem.class))).thenAnswer(inv -> inv.getArgument(0));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of(existing));

        CartResponse response = cartService.addItem(request);

        verify(userRepository).findByIdForUpdate(userId);
        assertEquals(1, response.getTotalLineItems());
        assertEquals(5, response.getTotalQuantity());
        assertEquals(5, response.getSelectedQuantity());
        assertEquals(new BigDecimal("99.50"), response.getItems().getFirst().getDisplayUnitPrice());
        assertEquals(new BigDecimal("497.50"), response.getEstimatedSubtotal());
        assertTrue(response.getPricingNote().contains("recalculated at checkout"));
    }

    @Test
    void getCurrentCartUsesBasePriceWhenPriceOverrideNullAndExcludesUnselectedFromSubtotal() {
        UUID userId = UUID.randomUUID();
        User user = activeUser(userId);
        Product product = activeProduct(11, new BigDecimal("50.00"));

        ProductVariant selectedVariant = activeVariant(UUID.randomUUID(), product, 5, null);
        ProductVariant unselectedVariant = activeVariant(UUID.randomUUID(), product, 5, new BigDecimal("40.00"));

        CartItem item1 = new CartItem();
        item1.setId(UUID.randomUUID());
        item1.setUser(user);
        item1.setVariant(selectedVariant);
        item1.setQuantity(2);
        item1.setSelected(true);

        CartItem item2 = new CartItem();
        item2.setId(UUID.randomUUID());
        item2.setUser(user);
        item2.setVariant(unselectedVariant);
        item2.setQuantity(1);
        item2.setSelected(false);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of(item1, item2));

        CartResponse response = cartService.getCurrentCart();

        assertEquals(2, response.getTotalLineItems());
        assertEquals(3, response.getTotalQuantity());
        assertEquals(2, response.getSelectedQuantity());
        assertEquals(new BigDecimal("100.00"), response.getEstimatedSubtotal());
    }

    @Test
    void addItemRejectsInvalidQuantityInactiveProductAndInsufficientStock() {
        UUID userId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        User user = activeUser(userId);

        AddCartItemRequest zeroQty = new AddCartItemRequest();
        zeroQty.setVariantId(variantId);
        zeroQty.setQuantity(0);
        assertThrows(BadRequestException.class, () -> cartService.addItem(zeroQty));

        Product inactiveProduct = activeProduct(12, new BigDecimal("30.00"));
        inactiveProduct.setIsActive(false);
        ProductVariant variantOfInactiveProduct = activeVariant(variantId, inactiveProduct, 5, null);

        AddCartItemRequest validReq = new AddCartItemRequest();
        validReq.setVariantId(variantId);
        validReq.setQuantity(2);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(productVariantRepository.findByIdAndDeletedAtIsNull(variantId))
                .thenReturn(Optional.of(variantOfInactiveProduct));
        assertThrows(BadRequestException.class, () -> cartService.addItem(validReq));

        Product activeProd = activeProduct(13, new BigDecimal("30.00"));
        ProductVariant lowStockVariant = activeVariant(variantId, activeProd, 1, null);
        when(productVariantRepository.findByIdAndDeletedAtIsNull(variantId))
                .thenReturn(Optional.of(lowStockVariant));
        when(cartItemRepository.findByUserIdAndVariantId(userId, variantId)).thenReturn(Optional.empty());

        assertThrows(ConflictException.class, () -> cartService.addItem(validReq));
        verify(cartItemRepository, never()).save(any());
    }

    @Test
    void addItemRejectsSoftDeletedOrMissingVariant() {
        UUID userId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        User user = activeUser(userId);

        AddCartItemRequest request = new AddCartItemRequest();
        request.setVariantId(variantId);
        request.setQuantity(1);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(productVariantRepository.findByIdAndDeletedAtIsNull(variantId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> cartService.addItem(request));
        verify(cartItemRepository, never()).save(any());
    }

    @Test
    void updateAndRemoveEnforceOwnershipAndRejectInactiveUser() {
        UUID userId = UUID.randomUUID();
        UUID otherUsersItemId = UUID.randomUUID();
        User user = activeUser(userId);

        UpdateCartItemRequest updateReq = new UpdateCartItemRequest();
        updateReq.setQuantity(2);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(cartItemRepository.findByIdAndUserId(otherUsersItemId, userId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> cartService.updateItem(otherUsersItemId, updateReq));
        assertThrows(ResourceNotFoundException.class, () -> cartService.removeItem(otherUsersItemId));
        verify(cartItemRepository, never()).delete(any());

        User disabledUser = activeUser(userId);
        disabledUser.setActive(false);
        when(userRepository.findById(userId)).thenReturn(Optional.of(disabledUser));
        assertThrows(UnauthorizedException.class, () -> cartService.getCurrentCart());
    }

    @Test
    void clearCartAcquiresLockAndDeletesUserItemsAndMutatingMethodsAreTransactional() throws NoSuchMethodException {
        UUID userId = UUID.randomUUID();
        User user = activeUser(userId);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));

        cartService.clearCart();
        verify(userRepository).findByIdForUpdate(userId);
        verify(cartItemRepository).deleteByUserId(userId);

        for (String methodName : List.of("addItem", "selectAllItems", "moveItemToWishlist", "clearCart")) {
            Method method = findMethod(methodName);
            Transactional tx = method.getAnnotation(Transactional.class);
            assertNotNull(tx);
            assertFalse(tx.readOnly());
        }
    }

    @Test
    void getCurrentCartComputesShippingEstimateAcrossThresholdAndUnselectedStates() {
        UUID userId = UUID.randomUUID();
        User user = activeUser(userId);
        Product product = activeProduct(14, new BigDecimal("40.00"));
        ProductVariant variant = activeVariant(UUID.randomUUID(), product, 5, null);

        CartItem item = new CartItem();
        item.setId(UUID.randomUUID());
        item.setUser(user);
        item.setVariant(variant);
        item.setQuantity(2);
        item.setSelected(true);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of(item));

        CartResponse underThreshold = cartService.getCurrentCart();
        assertEquals(new BigDecimal("80.00"), underThreshold.getEstimatedSubtotal());
        assertEquals(new BigDecimal("2.50"), underThreshold.getEstimatedShippingFee());
        assertEquals(new BigDecimal("100.00"), underThreshold.getFreeShippingThreshold());
        assertEquals(new BigDecimal("82.50"), underThreshold.getEstimatedTotal());

        item.setQuantity(3);
        CartResponse atThreshold = cartService.getCurrentCart();
        assertEquals(new BigDecimal("120.00"), atThreshold.getEstimatedSubtotal());
        assertEquals(new BigDecimal("0.00"), atThreshold.getEstimatedShippingFee());
        assertEquals(new BigDecimal("120.00"), atThreshold.getEstimatedTotal());

        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of());
        CartResponse emptyCart = cartService.getCurrentCart();
        assertEquals(new BigDecimal("0.00"), emptyCart.getEstimatedSubtotal());
        assertEquals(new BigDecimal("0.00"), emptyCart.getEstimatedShippingFee());
        assertEquals(new BigDecimal("0.00"), emptyCart.getEstimatedTotal());
    }

    @Test
    void moveItemToWishlistMovesOwnedItemAndPreservesCartItemOnWishlistFailure() {
        UUID userId = UUID.randomUUID();
        UUID cartItemId = UUID.randomUUID();
        User user = activeUser(userId);
        Product product = activeProduct(15, new BigDecimal("75.00"));
        ProductVariant variant = activeVariant(UUID.randomUUID(), product, 5, null);

        CartItem item = new CartItem();
        item.setId(cartItemId);
        item.setUser(user);
        item.setVariant(variant);
        item.setQuantity(1);
        item.setSelected(true);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(cartItemRepository.findByIdAndUserId(cartItemId, userId)).thenReturn(Optional.of(item));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of());

        CartResponse moved = cartService.moveItemToWishlist(cartItemId);
        verify(wishlistService).addToWishlist(15);
        verify(cartItemRepository).delete(item);
        assertEquals(0, moved.getTotalLineItems());
        assertEquals(new BigDecimal("0.00"), moved.getEstimatedTotal());

        UUID missingId = UUID.randomUUID();
        when(cartItemRepository.findByIdAndUserId(missingId, userId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> cartService.moveItemToWishlist(missingId));

        when(wishlistService.addToWishlist(15)).thenThrow(new ResourceNotFoundException("Product not found."));
        assertThrows(ResourceNotFoundException.class, () -> cartService.moveItemToWishlist(cartItemId));
        verify(cartItemRepository, org.mockito.Mockito.times(1)).delete(item);
    }

    @Test
    void selectAllItemsUpdatesAllCartItemsAndReturnsOriginalPrice() {
        UUID userId = UUID.randomUUID();
        User user = activeUser(userId);
        Product product = activeProduct(10, new BigDecimal("100.00"));
        product.setOriginalPrice(new BigDecimal("140.00"));
        ProductVariant variant = activeVariant(UUID.randomUUID(), product, 5, null);

        CartItem item = new CartItem();
        item.setId(UUID.randomUUID());
        item.setUser(user);
        item.setVariant(variant);
        item.setQuantity(2);
        item.setSelected(true);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of(item));

        CartResponse unselected = cartService.selectAllItems(false);
        assertFalse(item.isSelected());
        assertEquals(0, unselected.getSelectedQuantity());
        assertEquals(new BigDecimal("0.00"), unselected.getEstimatedSubtotal());
        assertEquals(new BigDecimal("140.00"), unselected.getItems().getFirst().getOriginalPrice());

        CartResponse reselected = cartService.selectAllItems(true);
        assertTrue(item.isSelected());
        assertEquals(2, reselected.getSelectedQuantity());
        assertEquals(new BigDecimal("200.00"), reselected.getEstimatedSubtotal());
    }

    private Method findMethod(String name) {
        for (Method method : CartServiceImpl.class.getDeclaredMethods()) {
            if (method.getName().equals(name)) {
                return method;
            }
        }
        throw new AssertionError("Missing method: " + name);
    }

    private User activeUser(UUID id) {
        User user = new User();
        user.setId(id);
        user.setEmail("customer@test.com");
        user.setRole(Role.ROLE_CUSTOMER);
        user.setActive(true);
        return user;
    }

    private Product activeProduct(Integer id, BigDecimal basePrice) {
        Product product = new Product();
        product.setId(id);
        product.setUuidId(UUID.randomUUID());
        product.setTitle("Cashmere Coat");
        product.setBrand("MA Atelier");
        product.setBasePrice(basePrice);
        product.setOriginalPrice(basePrice);
        product.setIsActive(true);
        product.setDeletedAt(null);

        ProductImage img = new ProductImage();
        img.setId(UUID.randomUUID());
        img.setImageUrl("https://cdn.example.com/coat.webp");
        img.setDisplayOrder(0);
        product.setImages(List.of(img));
        return product;
    }

    private ProductVariant activeVariant(UUID id, Product product, int stock, BigDecimal priceOverride) {
        ProductVariant variant = new ProductVariant();
        variant.setId(id);
        variant.setProduct(product);
        variant.setSku("MA-COAT-" + id.toString().substring(0, 4));
        variant.setColorName("Noir");
        variant.setColorHex("#111111");
        variant.setSize("M");
        variant.setStockQuantity(stock);
        variant.setPriceOverride(priceOverride);
        variant.setIsActive(true);
        variant.setDeletedAt(null);
        variant.setCreatedAt(Instant.now());
        return variant;
    }
}
