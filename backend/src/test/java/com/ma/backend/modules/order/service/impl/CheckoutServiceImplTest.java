package com.ma.backend.modules.order.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.config.ShippingPolicyProperties;
import com.ma.backend.modules.address.entity.UserAddress;
import com.ma.backend.modules.address.repository.UserAddressRepository;
import com.ma.backend.modules.cart.entity.CartItem;
import com.ma.backend.modules.cart.repository.CartItemRepository;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductImage;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.cms.dto.response.PaymentMethodOptionResponse;
import com.ma.backend.modules.cms.service.StoreSettingsService;
import com.ma.backend.modules.inventory.service.InventoryReservationService;
import com.ma.backend.modules.order.dto.request.CheckoutPreviewRequest;
import com.ma.backend.modules.order.dto.request.PlaceOrderRequest;
import com.ma.backend.modules.order.dto.response.CheckoutOrderResponse;
import com.ma.backend.modules.order.dto.response.CheckoutPreviewResponse;
import com.ma.backend.modules.order.entity.Order;
import com.ma.backend.modules.order.entity.OrderItem;
import com.ma.backend.modules.order.entity.OrderStatusHistory;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.order.repository.OrderRepository;
import com.ma.backend.modules.order.repository.OrderStatusHistoryRepository;
import com.ma.backend.modules.payment.config.PaymentExpiryProperties;
import com.ma.backend.modules.payment.config.RefundProperties;
import com.ma.backend.modules.payment.entity.PaymentStatusHistory;
import com.ma.backend.modules.payment.entity.PaymentTransaction;
import com.ma.backend.modules.payment.enums.PaymentMethod;
import com.ma.backend.modules.payment.enums.PaymentStatus;
import com.ma.backend.modules.payment.repository.PaymentStatusHistoryRepository;
import com.ma.backend.modules.payment.repository.PaymentTransactionRepository;
import com.ma.backend.modules.payment.service.BakongPaymentService;
import com.ma.backend.modules.promotion.dto.AppliedPromotionResult;
import com.ma.backend.modules.promotion.service.PromotionService;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.security.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CheckoutServiceImplTest {

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private UserAddressRepository userAddressRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderStatusHistoryRepository orderStatusHistoryRepository;

    @Mock
    private InventoryReservationService inventoryReservationService;

    @Mock
    private PromotionService promotionService;

    @Mock
    private StoreSettingsService storeSettingsService;

    @Mock
    private CurrentUserService currentUserService;

    @Mock
    private PaymentTransactionRepository paymentTransactionRepository;

    @Mock
    private PaymentStatusHistoryRepository paymentStatusHistoryRepository;

    @Mock
    private BakongPaymentService bakongPaymentService;

    private PaymentExpiryProperties paymentExpiryProperties;
    private ShippingPolicyProperties shippingPolicyProperties;
    private RefundProperties refundProperties;
    private CheckoutServiceImpl checkoutService;

    @BeforeEach
    void setUp() {
        paymentExpiryProperties = new PaymentExpiryProperties();
        shippingPolicyProperties = new ShippingPolicyProperties();
        refundProperties = new RefundProperties();
        checkoutService = new CheckoutServiceImpl(
                cartItemRepository,
                userAddressRepository,
                userRepository,
                orderRepository,
                orderStatusHistoryRepository,
                inventoryReservationService,
                promotionService,
                storeSettingsService,
                currentUserService,
                paymentExpiryProperties,
                shippingPolicyProperties,
                refundProperties,
                paymentTransactionRepository,
                paymentStatusHistoryRepository,
                bakongPaymentService
        );
        lenient().when(storeSettingsService.resolveDefaultPaymentMethod()).thenReturn(PaymentMethod.BAKONG_KHQR);
        lenient().when(storeSettingsService.isPaymentMethodEnabled(any(PaymentMethod.class))).thenReturn(true);
        lenient().when(storeSettingsService.getPaymentMethodOptions()).thenReturn(defaultPaymentOptions());
        lenient().when(paymentTransactionRepository.save(any(PaymentTransaction.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void previewCheckoutRecalculatesAuthoritativePricesAndAppliesShippingThreshold() {
        UUID userId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();
        User user = activeUser(userId);
        UserAddress address = validAddress(addressId, user);

        Product product = activeProduct(10, new BigDecimal("45.00"));
        ProductVariant selectedVariant = activeVariant(UUID.randomUUID(), product, "SKU-1", 5, new BigDecimal("39.995"));
        ProductVariant unselectedVariant = activeVariant(UUID.randomUUID(), product, "SKU-2", 5, new BigDecimal("200.00"));

        CartItem selected = cartItem(user, selectedVariant, 2, true);
        CartItem unselected = cartItem(user, unselectedVariant, 1, false);

        CheckoutPreviewRequest req = new CheckoutPreviewRequest();
        req.setShippingAddressId(addressId);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userAddressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(address));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of(selected, unselected));

        CheckoutPreviewResponse preview = checkoutService.previewCheckout(req);

        assertEquals(1, preview.getItems().size());
        assertEquals(new BigDecimal("40.00"), preview.getItems().getFirst().getUnitPrice());
        assertEquals(new BigDecimal("80.00"), preview.getSubtotal());
        assertEquals(new BigDecimal("2.50"), preview.getShippingFee());
        assertEquals(new BigDecimal("82.50"), preview.getTotalAmount());

        selected.setQuantity(3);
        CheckoutPreviewResponse freeShippingPreview = checkoutService.previewCheckout(req);
        assertEquals(new BigDecimal("120.00"), freeShippingPreview.getSubtotal());
        assertEquals(new BigDecimal("0.00"), freeShippingPreview.getShippingFee());
        assertEquals(new BigDecimal("120.00"), freeShippingPreview.getTotalAmount());
    }

    @Test
    void previewCheckoutRejectsCrossUserAddressAndEmptySelectedCart() {
        UUID userId = UUID.randomUUID();
        UUID otherAddressId = UUID.randomUUID();
        User user = activeUser(userId);

        CheckoutPreviewRequest req = new CheckoutPreviewRequest();
        req.setShippingAddressId(otherAddressId);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userAddressRepository.findByIdAndUserId(otherAddressId, userId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> checkoutService.previewCheckout(req));

        UserAddress ownedAddress = validAddress(otherAddressId, user);
        when(userAddressRepository.findByIdAndUserId(otherAddressId, userId)).thenReturn(Optional.of(ownedAddress));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of());

        assertThrows(BadRequestException.class, () -> checkoutService.previewCheckout(req));
    }

    @Test
    void placeOrderCreatesSnapshotReservesStockRecordsHistoryAndClearsOnlySelectedItems() {
        UUID userId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User user = activeUser(userId);
        UserAddress address = validAddress(addressId, user);
        Product product = activeProduct(15, new BigDecimal("60.00"));
        ProductVariant variant = activeVariant(UUID.randomUUID(), product, "SKU-15", 5, null);

        CartItem selected = cartItem(user, variant, 2, true);
        CartItem unselected = cartItem(user, activeVariant(UUID.randomUUID(), product, "SKU-16", 5, null), 1, false);

        PlaceOrderRequest req = new PlaceOrderRequest();
        req.setShippingAddressId(addressId);
        req.setNotes("  Leave at front desk  ");

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(orderRepository.findByCustomerIdAndIdempotencyKey(userId, "idem-1")).thenReturn(Optional.empty());
        when(userAddressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(address));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of(selected, unselected));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(orderId);
            o.setCreatedAt(Instant.now());
            return o;
        });

        CheckoutOrderResponse response = checkoutService.placeOrder(req, "idem-1");

        assertEquals(orderId, response.getOrderId());
        assertEquals(OrderStatus.PAYMENT_PENDING, response.getStatus());
        assertEquals("BAKONG_KHQR", response.getPaymentMethod());
        assertNotNull(response.getPaymentExpiresAt());
        assertEquals(new BigDecimal("120.00"), response.getSubtotal());
        assertEquals(new BigDecimal("0.00"), response.getShippingFee());
        assertEquals(new BigDecimal("120.00"), response.getTotalAmount());
        assertEquals("Leave at front desk", response.getNotes());
        assertEquals(1, response.getItems().size());
        assertEquals("Cashmere Scarf", response.getItems().getFirst().getTitle());

        ArgumentCaptor<OrderStatusHistory> historyCaptor = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(orderStatusHistoryRepository).save(historyCaptor.capture());
        assertEquals("PAYMENT_PENDING", historyCaptor.getValue().getToStatus());

        verify(inventoryReservationService).reserveStock(
                eq("order:" + userId + ":idem-1"),
                eq(userId),
                eq(orderId),
                anyList(),
                eq(InventoryReservationService.DEFAULT_RESERVATION_TTL)
        );
        verify(inventoryReservationService, never()).consumeByOrderId(any());
        verify(paymentTransactionRepository, never()).save(any());
        verify(cartItemRepository).deleteAll(List.of(selected));
    }

    @Test
    void placeOrderReturnsExistingOrderIdempotentlyWithoutDuplicateReservation() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User user = activeUser(userId);
        Product product = activeProduct(20, new BigDecimal("50.00"));
        ProductVariant variant = activeVariant(UUID.randomUUID(), product, "SKU-20", 5, null);

        Order existing = new Order();
        existing.setId(orderId);
        existing.setOrderNumber("MA-EXISTING123");
        existing.setCustomer(user);
        existing.setStatus(OrderStatus.PAYMENT_PENDING);
        existing.setSubtotal(new BigDecimal("50.00"));
        existing.setShippingFee(new BigDecimal("2.50"));
        existing.setDiscountAmount(new BigDecimal("0.00"));
        existing.setTotalAmount(new BigDecimal("52.50"));
        existing.setRecipientName("Sok Dara");
        existing.setRecipientPhone("+85512345678");
        existing.setShippingStreet("Street 271");
        existing.setShippingCity("Phnom Penh");
        existing.setShippingCountry("Cambodia");

        OrderItem item = new OrderItem();
        item.setProduct(product);
        item.setVariant(variant);
        item.setSnapshotTitle("Cashmere Scarf");
        item.setSnapshotBrand("MA");
        item.setSnapshotColor("Noir");
        item.setSnapshotSize("M");
        item.setSnapshotUnitPrice(new BigDecimal("50.00"));
        item.setQuantity(1);
        existing.addItem(item);

        PlaceOrderRequest req = new PlaceOrderRequest();
        req.setShippingAddressId(UUID.randomUUID());
        req.setIdempotencyKey("idem-repeat");

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(orderRepository.findByCustomerIdAndIdempotencyKey(userId, "idem-repeat"))
                .thenReturn(Optional.of(existing));

        CheckoutOrderResponse response = checkoutService.placeOrder(req, null);

        assertEquals(orderId, response.getOrderId());
        assertEquals("MA-EXISTING123", response.getOrderNumber());
        verify(orderRepository, never()).saveAndFlush(any());
        verify(inventoryReservationService, never()).reserveStock(any(), any(), any(), anyList(), any());
        verify(cartItemRepository, never()).deleteAll(anyList());
    }

    @Test
    void placeOrderPropagatesReservationConflictAndDoesNotClearCart() {
        UUID userId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();
        User user = activeUser(userId);
        UserAddress address = validAddress(addressId, user);
        Product product = activeProduct(30, new BigDecimal("50.00"));
        ProductVariant variant = activeVariant(UUID.randomUUID(), product, "SKU-30", 2, null);
        CartItem selected = cartItem(user, variant, 2, true);

        PlaceOrderRequest req = new PlaceOrderRequest();
        req.setShippingAddressId(addressId);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(orderRepository.findByCustomerIdAndIdempotencyKey(userId, "idem-fail")).thenReturn(Optional.empty());
        when(userAddressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(address));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of(selected));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(UUID.randomUUID());
            return o;
        });
        when(inventoryReservationService.reserveStock(any(), any(), any(), anyList(), any()))
                .thenThrow(new ConflictException("Insufficient stock"));

        assertThrows(ConflictException.class, () -> checkoutService.placeOrder(req, "idem-fail"));
        verify(cartItemRepository, never()).deleteAll(anyList());
    }

    @Test
    void placeOrderUsesConfiguredPaymentExpiryDurationForOrderAndReservation() {
        paymentExpiryProperties.setTtlMinutes(20);
        UUID userId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();
        User user = activeUser(userId);
        UserAddress address = validAddress(addressId, user);
        Product product = activeProduct(10, new BigDecimal("50.00"));
        ProductVariant variant = activeVariant(UUID.randomUUID(), product, "SKU-TTL", 5, null);
        CartItem selected = cartItem(user, variant, 1, true);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(orderRepository.findByCustomerIdAndIdempotencyKey(userId, "idem-ttl")).thenReturn(Optional.empty());
        when(userAddressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(address));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of(selected));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(UUID.randomUUID());
            return o;
        });

        PlaceOrderRequest req = new PlaceOrderRequest();
        req.setShippingAddressId(addressId);

        checkoutService.placeOrder(req, "idem-ttl");

        verify(inventoryReservationService).reserveStock(
                any(),
                eq(userId),
                any(),
                anyList(),
                eq(Duration.ofMinutes(20))
        );
    }

    @Test
    void placeOrderAppliesPromoDiscountRecordsPromotionIdAndRedeemsUsage() {
        UUID userId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID promoId = UUID.randomUUID();
        User user = activeUser(userId);
        UserAddress address = validAddress(addressId, user);
        Product product = activeProduct(15, new BigDecimal("60.00"));
        ProductVariant variant = activeVariant(UUID.randomUUID(), product, "SKU-15", 5, null);
        CartItem selected = cartItem(user, variant, 2, true);

        PlaceOrderRequest req = new PlaceOrderRequest();
        req.setShippingAddressId(addressId);
        req.setPromoCode("save20");

        AppliedPromotionResult applied = new AppliedPromotionResult(promoId, "SAVE20", new BigDecimal("24.00"));
        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(orderRepository.findByCustomerIdAndIdempotencyKey(userId, "idem-promo")).thenReturn(Optional.empty());
        when(userAddressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(address));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of(selected));
        when(promotionService.previewPromotionForCheckout(userId, "save20", new BigDecimal("120.00")))
                .thenReturn(applied);
        when(promotionService.redeemPromotionForOrder(userId, orderId, "save20", new BigDecimal("120.00")))
                .thenReturn(applied);
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(orderId);
            o.setCreatedAt(Instant.now());
            return o;
        });

        CheckoutOrderResponse response = checkoutService.placeOrder(req, "idem-promo");

        assertEquals("SAVE20", response.getAppliedPromoCode());
        assertEquals(new BigDecimal("24.00"), response.getDiscountAmount());
        assertEquals(new BigDecimal("96.00"), response.getTotalAmount());
        verify(promotionService).redeemPromotionForOrder(userId, orderId, "save20", new BigDecimal("120.00"));
    }

    @Test
    void previewCheckoutUsesConfiguredStoreExchangeRateKhr() {
        UUID userId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();
        User user = activeUser(userId);
        UserAddress address = validAddress(addressId, user);
        Product product = activeProduct(10, new BigDecimal("50.00"));
        ProductVariant variant = activeVariant(UUID.randomUUID(), product, "SKU-FX", 5, null);
        CartItem selected = cartItem(user, variant, 1, true);

        CheckoutPreviewRequest req = new CheckoutPreviewRequest();
        req.setShippingAddressId(addressId);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userAddressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(address));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of(selected));
        when(storeSettingsService.getActiveExchangeRateKhr()).thenReturn(new BigDecimal("4050.50"));

        CheckoutPreviewResponse preview = checkoutService.previewCheckout(req);
        assertEquals(new BigDecimal("4050.50"), preview.getExchangeRate());
        assertNotNull(preview.getEstimatedShipDate());
        assertEquals(7, preview.getRefundWindowDays());
    }

    @Test
    void previewCheckoutReturnsAvailablePaymentMethodsAndResolvesRequestedCod() {
        UUID userId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();
        User user = activeUser(userId);
        UserAddress address = validAddress(addressId, user);
        Product product = activeProduct(10, new BigDecimal("50.00"));
        ProductVariant variant = activeVariant(UUID.randomUUID(), product, "SKU-COD", 5, null);
        CartItem selected = cartItem(user, variant, 1, true);

        CheckoutPreviewRequest req = new CheckoutPreviewRequest();
        req.setShippingAddressId(addressId);
        req.setPaymentMethod("cash_on_delivery");

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userAddressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(address));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of(selected));

        CheckoutPreviewResponse preview = checkoutService.previewCheckout(req);

        assertEquals("CASH_ON_DELIVERY", preview.getPaymentMethod());
        assertNotNull(preview.getAvailablePaymentMethods());
        assertEquals(2, preview.getAvailablePaymentMethods().size());
    }

    @Test
    void previewCheckoutRejectsDisabledOrInvalidPaymentMethod() {
        UUID userId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();
        User user = activeUser(userId);
        UserAddress address = validAddress(addressId, user);
        Product product = activeProduct(10, new BigDecimal("50.00"));
        ProductVariant variant = activeVariant(UUID.randomUUID(), product, "SKU-PM", 5, null);
        CartItem selected = cartItem(user, variant, 1, true);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userAddressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(address));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of(selected));
        when(storeSettingsService.isPaymentMethodEnabled(PaymentMethod.BAKONG_KHQR)).thenReturn(false);

        CheckoutPreviewRequest disabledReq = new CheckoutPreviewRequest();
        disabledReq.setShippingAddressId(addressId);
        disabledReq.setPaymentMethod("BAKONG_KHQR");

        ConflictException ex = assertThrows(ConflictException.class, () -> checkoutService.previewCheckout(disabledReq));
        assertEquals("PAYMENT_METHOD_UNAVAILABLE", ex.getErrorCode());

        CheckoutPreviewRequest invalidReq = new CheckoutPreviewRequest();
        invalidReq.setShippingAddressId(addressId);
        invalidReq.setPaymentMethod("CRYPTO");

        assertThrows(BadRequestException.class, () -> checkoutService.previewCheckout(invalidReq));
    }

    @Test
    void placeOrderWithCashOnDeliveryEntersProcessingConsumesStockAndCreatesPendingCodPayment() {
        UUID userId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User user = activeUser(userId);
        UserAddress address = validAddress(addressId, user);
        Product product = activeProduct(15, new BigDecimal("60.00"));
        ProductVariant variant = activeVariant(UUID.randomUUID(), product, "SKU-COD-1", 5, null);
        CartItem selected = cartItem(user, variant, 2, true);

        PlaceOrderRequest req = new PlaceOrderRequest();
        req.setShippingAddressId(addressId);
        req.setPaymentMethod("CASH_ON_DELIVERY");

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(orderRepository.findByCustomerIdAndIdempotencyKey(userId, "idem-cod")).thenReturn(Optional.empty());
        when(userAddressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(address));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of(selected));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(orderId);
            o.setCreatedAt(Instant.now());
            return o;
        });

        CheckoutOrderResponse response = checkoutService.placeOrder(req, "idem-cod");

        assertEquals(orderId, response.getOrderId());
        assertEquals(OrderStatus.PROCESSING, response.getStatus());
        assertEquals("CASH_ON_DELIVERY", response.getPaymentMethod());
        assertNull(response.getPaymentExpiresAt());

        ArgumentCaptor<OrderStatusHistory> orderHistoryCaptor = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(orderStatusHistoryRepository).save(orderHistoryCaptor.capture());
        assertEquals("PROCESSING", orderHistoryCaptor.getValue().getToStatus());
        assertEquals("Order placed (Cash on Delivery); awaiting fulfillment", orderHistoryCaptor.getValue().getNote());

        verify(inventoryReservationService).reserveStock(
                eq("order:" + userId + ":idem-cod"),
                eq(userId),
                eq(orderId),
                anyList(),
                eq(InventoryReservationService.DEFAULT_RESERVATION_TTL)
        );
        verify(inventoryReservationService).consumeByOrderId(orderId);

        ArgumentCaptor<PaymentTransaction> paymentCaptor = ArgumentCaptor.forClass(PaymentTransaction.class);
        verify(paymentTransactionRepository).save(paymentCaptor.capture());
        PaymentTransaction savedPayment = paymentCaptor.getValue();
        assertEquals("CASH_ON_DELIVERY", savedPayment.getProvider());
        assertEquals(PaymentStatus.PENDING, savedPayment.getStatus());
        assertEquals(new BigDecimal("120.00"), savedPayment.getAmount());
        assertEquals("USD", savedPayment.getCurrency());
        assertEquals(response.getOrderNumber(), savedPayment.getBillNumber());
        assertNull(savedPayment.getMerchantAccountId());
        assertNull(savedPayment.getKhqrPayload());
        assertNull(savedPayment.getKhqrMd5());
        assertNull(savedPayment.getExpiresAt());

        ArgumentCaptor<PaymentStatusHistory> paymentHistoryCaptor = ArgumentCaptor.forClass(PaymentStatusHistory.class);
        verify(paymentStatusHistoryRepository).save(paymentHistoryCaptor.capture());
        assertNull(paymentHistoryCaptor.getValue().getFromStatus());
        assertEquals("PENDING", paymentHistoryCaptor.getValue().getToStatus());
        assertEquals("COD_ORDER_PLACED", paymentHistoryCaptor.getValue().getSource());

        verify(cartItemRepository).deleteAll(List.of(selected));
    }

    @Test
    void placeOrderDefaultsToStoreConfiguredPaymentMethodWhenOmitted() {
        UUID userId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User user = activeUser(userId);
        UserAddress address = validAddress(addressId, user);
        Product product = activeProduct(15, new BigDecimal("60.00"));
        ProductVariant variant = activeVariant(UUID.randomUUID(), product, "SKU-DEF", 5, null);
        CartItem selected = cartItem(user, variant, 1, true);

        PlaceOrderRequest req = new PlaceOrderRequest();
        req.setShippingAddressId(addressId);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(orderRepository.findByCustomerIdAndIdempotencyKey(userId, "idem-def")).thenReturn(Optional.empty());
        when(userAddressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(address));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of(selected));
        when(storeSettingsService.resolveDefaultPaymentMethod()).thenReturn(PaymentMethod.CASH_ON_DELIVERY);
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(orderId);
            o.setCreatedAt(Instant.now());
            return o;
        });

        CheckoutOrderResponse response = checkoutService.placeOrder(req, "idem-def");

        assertEquals(OrderStatus.PROCESSING, response.getStatus());
        assertEquals("CASH_ON_DELIVERY", response.getPaymentMethod());
        verify(inventoryReservationService).consumeByOrderId(orderId);
    }

    @Test
    void placeOrderRejectsDisabledPaymentMethodWithoutPersistingOrderOrClearingCart() {
        UUID userId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();
        User user = activeUser(userId);
        UserAddress address = validAddress(addressId, user);
        Product product = activeProduct(15, new BigDecimal("60.00"));
        ProductVariant variant = activeVariant(UUID.randomUUID(), product, "SKU-DIS", 5, null);
        CartItem selected = cartItem(user, variant, 1, true);

        PlaceOrderRequest req = new PlaceOrderRequest();
        req.setShippingAddressId(addressId);
        req.setPaymentMethod("BAKONG_KHQR");

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
        when(orderRepository.findByCustomerIdAndIdempotencyKey(userId, "idem-dis")).thenReturn(Optional.empty());
        when(userAddressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(address));
        when(cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId)).thenReturn(List.of(selected));
        when(storeSettingsService.isPaymentMethodEnabled(PaymentMethod.BAKONG_KHQR)).thenReturn(false);

        ConflictException ex = assertThrows(ConflictException.class, () -> checkoutService.placeOrder(req, "idem-dis"));
        assertEquals("PAYMENT_METHOD_UNAVAILABLE", ex.getErrorCode());

        verify(orderRepository, never()).saveAndFlush(any());
        verify(inventoryReservationService, never()).reserveStock(any(), any(), any(), anyList(), any());
        verify(paymentTransactionRepository, never()).save(any());
        verify(cartItemRepository, never()).deleteAll(anyList());
    }

    @Test
    void switchToCashKeepsAnOrderWhoseQrWasJustPaid() {
        UUID userId = UUID.randomUUID();
        Order order = pendingKhqrOrder(userId, Instant.now().plusSeconds(120));
        when(paymentTransactionRepository.findByOrderIdForUpdate(order.getId()))
                .thenReturn(List.of(new PaymentTransaction()));
        when(bakongPaymentService.confirmPaidBeforeExpiry(order.getId())).thenAnswer(inv -> {
            order.setStatus(OrderStatus.PAID);
            return true;
        });

        CheckoutOrderResponse response = checkoutService.switchToCashOnDelivery(order.getId());

        assertEquals(OrderStatus.PAID, response.getStatus());
        assertEquals("BAKONG_KHQR", response.getPaymentMethod());
        verify(paymentTransactionRepository, never()).save(any());
        verify(inventoryReservationService, never()).consumeByOrderId(any());
    }

    @Test
    void switchToCashIsRefusedOnceTheTimeToPayIsOver() {
        Order order = pendingKhqrOrder(UUID.randomUUID(), Instant.now().minusSeconds(1));

        assertThrows(ConflictException.class, () -> checkoutService.switchToCashOnDelivery(order.getId()));
        assertEquals(OrderStatus.PAYMENT_PENDING, order.getStatus());
    }

    private Order pendingKhqrOrder(UUID userId, Instant expiresAt) {
        User user = activeUser(userId);
        Order order = new Order();
        order.setId(UUID.randomUUID());
        order.setCustomer(user);
        order.setStatus(OrderStatus.PAYMENT_PENDING);
        order.setPaymentMethod("BAKONG_KHQR");
        order.setKhqrExpiresAt(expiresAt);
        order.setCreatedAt(Instant.now());
        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(orderRepository.findByIdForUpdate(order.getId())).thenReturn(Optional.of(order));
        return order;
    }

    private List<PaymentMethodOptionResponse> defaultPaymentOptions() {
        return List.of(
                PaymentMethodOptionResponse.builder()
                        .code(PaymentMethod.BAKONG_KHQR.name())
                        .label(PaymentMethod.BAKONG_KHQR.getLabel())
                        .description(PaymentMethod.BAKONG_KHQR.getDescription())
                        .enabled(true)
                        .isDefault(true)
                        .build(),
                PaymentMethodOptionResponse.builder()
                        .code(PaymentMethod.CASH_ON_DELIVERY.name())
                        .label(PaymentMethod.CASH_ON_DELIVERY.getLabel())
                        .description(PaymentMethod.CASH_ON_DELIVERY.getDescription())
                        .enabled(true)
                        .isDefault(false)
                        .build()
        );
    }

    private User activeUser(UUID id) {
        User u = new User();
        u.setId(id);
        u.setEmail("shopper@test.com");
        u.setRole(Role.ROLE_CUSTOMER);
        u.setActive(true);
        return u;
    }

    private UserAddress validAddress(UUID id, User user) {
        UserAddress a = new UserAddress();
        a.setId(id);
        a.setUser(user);
        a.setLabel("Home");
        a.setRecipientName("Sok Dara");
        a.setPhone("+85512345678");
        a.setStreet("House 12, Street 271");
        a.setCity("Phnom Penh");
        a.setCountry("Cambodia");
        return a;
    }

    private Product activeProduct(Integer id, BigDecimal basePrice) {
        Product p = new Product();
        p.setId(id);
        p.setUuidId(UUID.randomUUID());
        p.setTitle("Cashmere Scarf");
        p.setBrand("MA");
        p.setBasePrice(basePrice);
        p.setOriginalPrice(basePrice);
        p.setIsActive(true);
        ProductImage img = new ProductImage();
        img.setImageUrl("https://cdn.example.com/scarf.webp");
        p.setImages(List.of(img));
        return p;
    }

    private ProductVariant activeVariant(UUID id, Product p, String sku, int stock, BigDecimal priceOverride) {
        ProductVariant v = new ProductVariant();
        v.setId(id);
        v.setProduct(p);
        v.setSku(sku);
        v.setColorName("Noir");
        v.setColorHex("#111111");
        v.setSize("M");
        v.setStockQuantity(stock);
        v.setPriceOverride(priceOverride);
        v.setIsActive(true);
        return v;
    }

    private CartItem cartItem(User user, ProductVariant variant, int qty, boolean selected) {
        CartItem item = new CartItem();
        item.setId(UUID.randomUUID());
        item.setUser(user);
        item.setVariant(variant);
        item.setQuantity(qty);
        item.setSelected(selected);
        return item;
    }
}
