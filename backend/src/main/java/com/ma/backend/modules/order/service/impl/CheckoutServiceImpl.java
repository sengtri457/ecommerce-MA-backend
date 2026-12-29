package com.ma.backend.modules.order.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.PaymentProviderException;
import com.ma.backend.common.exception.PaymentVerificationMismatchException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.config.ShippingPolicyProperties;
import com.ma.backend.modules.address.entity.UserAddress;
import com.ma.backend.modules.address.repository.UserAddressRepository;
import com.ma.backend.modules.cart.entity.CartItem;
import com.ma.backend.modules.cart.repository.CartItemRepository;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductImage;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.cms.service.StoreSettingsService;
import com.ma.backend.modules.inventory.dto.ReservationItemCommand;
import com.ma.backend.modules.inventory.service.InventoryReservationService;
import com.ma.backend.modules.order.dto.request.CheckoutPreviewRequest;
import com.ma.backend.modules.order.dto.request.PlaceOrderRequest;
import com.ma.backend.modules.order.dto.response.CheckoutItemSnapshotResponse;
import com.ma.backend.modules.order.dto.response.CheckoutOrderResponse;
import com.ma.backend.modules.order.dto.response.CheckoutPreviewResponse;
import com.ma.backend.modules.order.dto.response.ShippingAddressSnapshotResponse;
import com.ma.backend.modules.order.entity.Order;
import com.ma.backend.modules.order.entity.OrderItem;
import com.ma.backend.modules.order.entity.OrderStatusHistory;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.order.repository.OrderRepository;
import com.ma.backend.modules.order.repository.OrderStatusHistoryRepository;
import com.ma.backend.modules.order.service.CheckoutService;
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
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.security.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CheckoutServiceImpl implements CheckoutService {

    public static final BigDecimal FREE_SHIPPING_THRESHOLD = new BigDecimal("100.00");
    public static final BigDecimal STANDARD_SHIPPING_FEE = new BigDecimal("2.50");
    public static final String DEFAULT_CURRENCY = "USD";
    public static final BigDecimal DEFAULT_EXCHANGE_RATE = new BigDecimal("4100.00");
    public static final String DEFAULT_PAYMENT_METHOD = "BAKONG_KHQR";

    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 100;

    private final CartItemRepository cartItemRepository;
    private final UserAddressRepository userAddressRepository;
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final InventoryReservationService inventoryReservationService;
    private final PromotionService promotionService;
    private final StoreSettingsService storeSettingsService;
    private final CurrentUserService currentUserService;
    private final PaymentExpiryProperties paymentExpiryProperties;
    private final ShippingPolicyProperties shippingPolicyProperties;
    private final RefundProperties refundProperties;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final PaymentStatusHistoryRepository paymentStatusHistoryRepository;
    private final BakongPaymentService bakongPaymentService;

    @Override
    @Transactional(readOnly = true)
    public CheckoutPreviewResponse previewCheckout(CheckoutPreviewRequest request) {
        if (request == null || request.getShippingAddressId() == null) {
            throw new BadRequestException("Shipping address ID is required.");
        }

        UUID userId = currentUserService.getUserId();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        verifyActive(user);

        UserAddress address = loadOwnedValidAddress(request.getShippingAddressId(), userId);
        List<CartItem> selectedItems = loadSelectedCartItems(userId);
        CalculatedCheckout calculated = calculateCheckout(selectedItems);
        PaymentMethod paymentMethod = resolveAndValidatePaymentMethod(request.getPaymentMethod());

        String appliedPromoCode = null;
        BigDecimal discountAmount = calculated.discountAmount();
        if (StringUtils.hasText(request.getPromoCode())) {
            AppliedPromotionResult applied = promotionService.previewPromotionForCheckout(
                    userId, request.getPromoCode(), calculated.subtotal()
            );
            appliedPromoCode = applied.code();
            discountAmount = applied.discountAmount();
        }
        BigDecimal finalTotal = calculated.subtotal()
                .add(calculated.shippingFee())
                .subtract(discountAmount)
                .setScale(2, RoundingMode.HALF_UP);

        return CheckoutPreviewResponse.builder()
                .items(calculated.itemSnapshots())
                .shippingAddress(toAddressSnapshot(address))
                .totalQuantity(calculated.totalQuantity())
                .subtotal(calculated.subtotal())
                .shippingFee(calculated.shippingFee())
                .discountAmount(discountAmount)
                .totalAmount(finalTotal)
                .appliedPromoCode(appliedPromoCode)
                .currency(DEFAULT_CURRENCY)
                .exchangeRate(resolveExchangeRate())
                .paymentMethod(paymentMethod.name())
                .availablePaymentMethods(storeSettingsService.getPaymentMethodOptions())
                .estimatedShipDate(shippingPolicyProperties.calculateEstimatedShipDate(Instant.now()))
                .refundWindowDays(refundProperties.resolvedWindowDays())
                .build();
    }

    @Override
    @Transactional
    public CheckoutOrderResponse placeOrder(PlaceOrderRequest request, String headerIdempotencyKey) {
        if (request == null || request.getShippingAddressId() == null) {
            throw new BadRequestException("Shipping address ID is required.");
        }

        String idempotencyKey = resolveIdempotencyKey(headerIdempotencyKey, request.getIdempotencyKey());
        UUID userId = currentUserService.getUserId();

        // Lock customer row so concurrent retries with the same idempotency key serialize cleanly.
        User customer = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        verifyActive(customer);

        Optional<Order> existingOrder = orderRepository.findByCustomerIdAndIdempotencyKey(userId, idempotencyKey);
        if (existingOrder.isPresent()) {
            Order existing = existingOrder.get();
            return toOrderResponse(existing, resolvePromoCode(existing));
        }

        UserAddress address = loadOwnedValidAddress(request.getShippingAddressId(), userId);
        List<CartItem> selectedItems = loadSelectedCartItems(userId);
        CalculatedCheckout calculated = calculateCheckout(selectedItems);
        PaymentMethod paymentMethod = resolveAndValidatePaymentMethod(request.getPaymentMethod());
        boolean isCod = paymentMethod == PaymentMethod.CASH_ON_DELIVERY;

        AppliedPromotionResult previewedPromo = null;
        BigDecimal discountAmount = calculated.discountAmount();
        if (StringUtils.hasText(request.getPromoCode())) {
            previewedPromo = promotionService.previewPromotionForCheckout(
                    userId, request.getPromoCode(), calculated.subtotal()
            );
            discountAmount = previewedPromo.discountAmount();
        }
        BigDecimal finalTotal = calculated.subtotal()
                .add(calculated.shippingFee())
                .subtract(discountAmount)
                .setScale(2, RoundingMode.HALF_UP);

        Instant now = Instant.now();
        Duration expiryTtl = paymentExpiryProperties.ttlDuration();
        OrderStatus initialStatus = isCod ? OrderStatus.PROCESSING : OrderStatus.PAYMENT_PENDING;
        Instant expiresAt = isCod ? null : now.plus(expiryTtl);

        Order order = new Order();
        order.setOrderNumber(generateOrderNumber());
        order.setIdempotencyKey(idempotencyKey);
        order.setCustomer(customer);
        order.setStatus(initialStatus);
        order.setPromotionId(previewedPromo != null ? previewedPromo.promotionId() : null);
        order.setSubtotal(calculated.subtotal());
        order.setShippingFee(calculated.shippingFee());
        order.setDiscountAmount(discountAmount);
        order.setTotalAmount(finalTotal);
        order.setShippingAddressId(address.getId());
        order.setRecipientName(address.getRecipientName().trim());
        order.setRecipientPhone(address.getPhone().trim());
        order.setShippingStreet(address.getStreet().trim());
        order.setShippingCity(address.getCity().trim());
        order.setShippingCountry(address.getCountry().trim());
        order.setDestinationLocation(address.getLocation());
        order.setPaymentMethod(paymentMethod.name());
        order.setPaymentCurrency(DEFAULT_CURRENCY);
        order.setExchangeRate(resolveExchangeRate());
        order.setKhqrExpiresAt(expiresAt);
        order.setNotes(StringUtils.hasText(request.getNotes()) ? request.getNotes().trim() : null);

        List<ReservationItemCommand> reservationCommands = new ArrayList<>(selectedItems.size());
        for (CartItem cartItem : selectedItems) {
            ProductVariant variant = cartItem.getVariant();
            Product product = variant.getProduct();
            BigDecimal unitPrice = resolveUnitPrice(variant, product);

            OrderItem orderItem = new OrderItem();
            orderItem.setProduct(product);
            orderItem.setVariant(variant);
            orderItem.setSnapshotTitle(product.getTitle());
            orderItem.setSnapshotBrand(product.getBrand());
            orderItem.setSnapshotColor(variant.getColorName());
            orderItem.setSnapshotSize(variant.getSize());
            orderItem.setSnapshotUnitPrice(unitPrice);
            orderItem.setQuantity(cartItem.getQuantity());
            orderItem.setSnapshotImageUrl(resolvePrimaryImage(product));
            order.addItem(orderItem);

            reservationCommands.add(new ReservationItemCommand(variant.getId(), cartItem.getQuantity()));
        }

        Order savedOrder = orderRepository.saveAndFlush(order);

        OrderStatusHistory initialHistory = new OrderStatusHistory();
        initialHistory.setOrder(savedOrder);
        initialHistory.setFromStatus(null);
        initialHistory.setToStatus(initialStatus.name());
        initialHistory.setChangedBy(customer);
        initialHistory.setNote(isCod
                ? "Order placed (Cash on Delivery); awaiting fulfillment"
                : "Order placed; awaiting payment");
        orderStatusHistoryRepository.save(initialHistory);

        // Reserve stock atomically inside the same transaction; ConflictException rolls back the order too.
        String reservationKey = "order:" + userId + ":" + idempotencyKey;
        inventoryReservationService.reserveStock(
                reservationKey,
                userId,
                savedOrder.getId(),
                reservationCommands,
                expiryTtl
        );

        if (isCod) {
            inventoryReservationService.consumeByOrderId(savedOrder.getId());
            createPendingCodPayment(savedOrder);
        }

        String appliedPromoCode = null;
        if (previewedPromo != null) {
            AppliedPromotionResult redeemed = promotionService.redeemPromotionForOrder(
                    userId, savedOrder.getId(), request.getPromoCode(), calculated.subtotal()
            );
            appliedPromoCode = redeemed.code();
        }

        cartItemRepository.deleteAll(selectedItems);

        return toOrderResponse(savedOrder, appliedPromoCode);
    }

    // shortcut: a QR saved before the switch can still be paid until it expires, and the store must refund that by hand;
    // upgrade when Bakong offers a way to cancel a QR.
    @Override
    @Transactional(noRollbackFor = PaymentVerificationMismatchException.class)
    public CheckoutOrderResponse switchToCashOnDelivery(UUID orderId) {
        UUID userId = currentUserService.getUserId();
        User customer = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        verifyActive(customer);
        Order order = orderRepository.findByIdForUpdate(orderId)
                .filter(found -> found.getCustomer().getId().equals(userId))
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));

        if (PaymentMethod.CASH_ON_DELIVERY.name().equalsIgnoreCase(order.getPaymentMethod())) {
            return toOrderResponse(order, resolvePromoCode(order));
        }
        if (order.getStatus() != OrderStatus.PAYMENT_PENDING
                || (order.getKhqrExpiresAt() != null && !order.getKhqrExpiresAt().isAfter(Instant.now()))) {
            throw new ConflictException("This order is no longer waiting for payment.");
        }
        resolveAndValidatePaymentMethod(PaymentMethod.CASH_ON_DELIVERY.name());

        List<PaymentTransaction> payments = paymentTransactionRepository.findByOrderIdForUpdate(orderId);
        // Without this check a customer who has just paid the QR would be charged again at the door.
        if (!payments.isEmpty() && isQrAlreadyPaid(orderId)) {
            return toOrderResponse(order, resolvePromoCode(order));
        }
        payments.stream()
                .filter(payment -> payment.getStatus() == PaymentStatus.PENDING)
                .forEach(this::closeKhqrPayment);
        // Only one payment per order may be pending, so the old one must be closed in the database first.
        paymentTransactionRepository.flush();

        inventoryReservationService.consumeByOrderId(orderId);
        order.setPaymentMethod(PaymentMethod.CASH_ON_DELIVERY.name());
        order.setKhqrExpiresAt(null);
        order.setStatus(OrderStatus.PROCESSING);
        Order saved = orderRepository.save(order);

        OrderStatusHistory history = new OrderStatusHistory();
        history.setOrder(saved);
        history.setFromStatus(OrderStatus.PAYMENT_PENDING.name());
        history.setToStatus(OrderStatus.PROCESSING.name());
        history.setChangedBy(customer);
        history.setNote("Customer switched to Cash on Delivery; awaiting fulfillment");
        orderStatusHistoryRepository.save(history);

        createPendingCodPayment(saved);
        return toOrderResponse(saved, resolvePromoCode(saved));
    }

    private boolean isQrAlreadyPaid(UUID orderId) {
        try {
            return bakongPaymentService.confirmPaidBeforeExpiry(orderId);
        } catch (PaymentProviderException ex) {
            // The expiry worker asks again once the QR can no longer be paid.
            return false;
        }
    }

    private void closeKhqrPayment(PaymentTransaction payment) {
        String reason = PaymentTransaction.SWITCHED_TO_CASH;
        payment.setStatus(PaymentStatus.FAILED);
        payment.setFailedAt(Instant.now());
        payment.setFailureReason(reason);
        paymentTransactionRepository.save(payment);

        PaymentStatusHistory history = new PaymentStatusHistory();
        history.setPayment(payment);
        history.setFromStatus(PaymentStatus.PENDING.name());
        history.setToStatus(PaymentStatus.FAILED.name());
        history.setSource("SWITCHED_TO_COD");
        history.setNote(reason);
        paymentStatusHistoryRepository.save(history);
    }

    private String resolvePromoCode(Order order) {
        return order.getPromotionId() != null ? promotionService.resolveCodeById(order.getPromotionId()) : null;
    }

    private PaymentMethod resolveAndValidatePaymentMethod(String requestedMethod) {
        PaymentMethod resolved;
        if (StringUtils.hasText(requestedMethod)) {
            resolved = PaymentMethod.fromValue(requestedMethod);
        } else {
            PaymentMethod defaultMethod = storeSettingsService.resolveDefaultPaymentMethod();
            resolved = defaultMethod != null ? defaultMethod : PaymentMethod.BAKONG_KHQR;
        }

        if (!storeSettingsService.isPaymentMethodEnabled(resolved)) {
            throw new ConflictException(
                    "PAYMENT_METHOD_UNAVAILABLE",
                    resolved.getLabel() + " is currently unavailable. Please choose another payment method."
            );
        }
        return resolved;
    }

    private void createPendingCodPayment(Order savedOrder) {
        PaymentTransaction codPayment = new PaymentTransaction();
        codPayment.setOrder(savedOrder);
        codPayment.setProvider(PaymentMethod.CASH_ON_DELIVERY.name());
        codPayment.setStatus(PaymentStatus.PENDING);
        codPayment.setAmount(savedOrder.getTotalAmount());
        codPayment.setCurrency(savedOrder.getPaymentCurrency());
        codPayment.setExchangeRate(savedOrder.getExchangeRate());
        codPayment.setBillNumber(savedOrder.getOrderNumber());
        PaymentTransaction savedPayment = paymentTransactionRepository.save(codPayment);

        PaymentStatusHistory paymentHistory = new PaymentStatusHistory();
        paymentHistory.setPayment(savedPayment != null ? savedPayment : codPayment);
        paymentHistory.setFromStatus(null);
        paymentHistory.setToStatus(PaymentStatus.PENDING.name());
        paymentHistory.setSource("COD_ORDER_PLACED");
        paymentHistory.setNote("Cash on Delivery payment pending collection upon delivery");
        paymentStatusHistoryRepository.save(paymentHistory);
    }

    private BigDecimal resolveExchangeRate() {
        BigDecimal configured = storeSettingsService.getActiveExchangeRateKhr();
        return (configured != null && configured.compareTo(BigDecimal.ZERO) > 0)
                ? configured.setScale(2, RoundingMode.HALF_UP)
                : DEFAULT_EXCHANGE_RATE;
    }

    private String resolveIdempotencyKey(String headerKey, String bodyKey) {
        String resolved = StringUtils.hasText(headerKey) ? headerKey.trim()
                : (StringUtils.hasText(bodyKey) ? bodyKey.trim() : null);
        if (!StringUtils.hasText(resolved)) {
            throw new BadRequestException("Idempotency key is required.");
        }
        if (resolved.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new BadRequestException("Idempotency key must not exceed 100 characters.");
        }
        return resolved;
    }

    private void verifyActive(User user) {
        if (!user.isActive()) {
            throw new UnauthorizedException("User account is inactive.");
        }
    }

    private UserAddress loadOwnedValidAddress(UUID addressId, UUID userId) {
        UserAddress address = userAddressRepository.findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Shipping address not found."));
        if (!StringUtils.hasText(address.getRecipientName())
                || !StringUtils.hasText(address.getPhone())
                || !StringUtils.hasText(address.getStreet())
                || !StringUtils.hasText(address.getCity())
                || !StringUtils.hasText(address.getCountry())) {
            throw new BadRequestException("Selected shipping address is missing required recipient or street details.");
        }
        return address;
    }

    private List<CartItem> loadSelectedCartItems(UUID userId) {
        List<CartItem> selected = cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .filter(CartItem::isSelected)
                .toList();
        if (selected.isEmpty()) {
            throw new BadRequestException("No selected items in shopping cart.");
        }
        return selected;
    }

    private CalculatedCheckout calculateCheckout(List<CartItem> selectedItems) {
        List<CheckoutItemSnapshotResponse> snapshots = new ArrayList<>(selectedItems.size());
        BigDecimal subtotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        int totalQuantity = 0;

        for (CartItem cartItem : selectedItems) {
            ProductVariant variant = cartItem.getVariant();
            Product product = variant != null ? variant.getProduct() : null;
            if (variant == null
                    || !Boolean.TRUE.equals(variant.getIsActive())
                    || variant.getDeletedAt() != null
                    || product == null
                    || !Boolean.TRUE.equals(product.getIsActive())
                    || product.getDeletedAt() != null) {
                throw new BadRequestException("Cart contains an unavailable product or variant.");
            }

            int stock = variant.getStockQuantity() != null ? variant.getStockQuantity() : 0;
            if (cartItem.getQuantity() <= 0) {
                throw new BadRequestException("Cart item quantity must be positive.");
            }
            if (stock < cartItem.getQuantity()) {
                throw new ConflictException("Insufficient stock for variant SKU " + variant.getSku());
            }

            BigDecimal unitPrice = resolveUnitPrice(variant, product);
            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(cartItem.getQuantity()))
                    .setScale(2, RoundingMode.HALF_UP);

            subtotal = subtotal.add(lineTotal);
            totalQuantity += cartItem.getQuantity();

            snapshots.add(CheckoutItemSnapshotResponse.builder()
                    .variantId(variant.getId())
                    .productId(product.getId())
                    .sku(variant.getSku())
                    .title(product.getTitle())
                    .brand(product.getBrand())
                    .colorName(variant.getColorName())
                    .size(variant.getSize())
                    .imageUrl(resolvePrimaryImage(product))
                    .unitPrice(unitPrice)
                    .quantity(cartItem.getQuantity())
                    .lineTotal(lineTotal)
                    .build());
        }

        BigDecimal shippingFee = shippingPolicyProperties.calculateShippingFee(subtotal);
        BigDecimal discountAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalAmount = subtotal.add(shippingFee).subtract(discountAmount)
                .setScale(2, RoundingMode.HALF_UP);

        return new CalculatedCheckout(snapshots, totalQuantity, subtotal, shippingFee, discountAmount, totalAmount);
    }

    private BigDecimal resolveUnitPrice(ProductVariant variant, Product product) {
        BigDecimal raw = variant.getPriceOverride() != null ? variant.getPriceOverride() : product.getBasePrice();
        return raw.setScale(2, RoundingMode.HALF_UP);
    }

    private String resolvePrimaryImage(Product product) {
        if (product.getImages() == null || product.getImages().isEmpty()) {
            return null;
        }
        return product.getImages().stream()
                .findFirst()
                .map(ProductImage::getImageUrl)
                .orElse(null);
    }

    private ShippingAddressSnapshotResponse toAddressSnapshot(UserAddress address) {
        return ShippingAddressSnapshotResponse.builder()
                .shippingAddressId(address.getId())
                .recipientName(address.getRecipientName())
                .recipientPhone(address.getPhone())
                .street(address.getStreet())
                .city(address.getCity())
                .country(address.getCountry())
                .build();
    }

    private CheckoutOrderResponse toOrderResponse(Order order, String appliedPromoCode) {
        List<CheckoutItemSnapshotResponse> itemResponses = order.getItems().stream()
                .map(item -> CheckoutItemSnapshotResponse.builder()
                        .variantId(item.getVariant().getId())
                        .productId(item.getProduct().getId())
                        .sku(item.getVariant().getSku())
                        .title(item.getSnapshotTitle())
                        .brand(item.getSnapshotBrand())
                        .colorName(item.getSnapshotColor())
                        .size(item.getSnapshotSize())
                        .imageUrl(item.getSnapshotImageUrl())
                        .unitPrice(item.getSnapshotUnitPrice())
                        .quantity(item.getQuantity())
                        .lineTotal(item.getSnapshotUnitPrice()
                                .multiply(BigDecimal.valueOf(item.getQuantity()))
                                .setScale(2, RoundingMode.HALF_UP))
                        .build())
                .toList();

        ShippingAddressSnapshotResponse addressSnapshot = ShippingAddressSnapshotResponse.builder()
                .shippingAddressId(order.getShippingAddressId())
                .recipientName(order.getRecipientName())
                .recipientPhone(order.getRecipientPhone())
                .street(order.getShippingStreet())
                .city(order.getShippingCity())
                .country(order.getShippingCountry())
                .build();

        return CheckoutOrderResponse.builder()
                .orderId(order.getId())
                .orderNumber(order.getOrderNumber())
                .status(order.getStatus())
                .paymentMethod(order.getPaymentMethod())
                .paymentExpiresAt(order.getKhqrExpiresAt())
                .currency(order.getPaymentCurrency())
                .exchangeRate(order.getExchangeRate())
                .subtotal(order.getSubtotal())
                .shippingFee(order.getShippingFee())
                .discountAmount(order.getDiscountAmount())
                .totalAmount(order.getTotalAmount())
                .appliedPromoCode(appliedPromoCode)
                .shippingAddress(addressSnapshot)
                .items(itemResponses)
                .notes(order.getNotes())
                .estimatedShipDate(
                        order.getStatus() == OrderStatus.CANCELLED || order.getStatus() == OrderStatus.REFUNDED
                                ? null
                                : shippingPolicyProperties.calculateEstimatedShipDate(order.getCreatedAt())
                )
                .refundWindowDays(refundProperties.resolvedWindowDays())
                .createdAt(order.getCreatedAt())
                .build();
    }

    private String generateOrderNumber() {
        return "MA-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
    }

    private record CalculatedCheckout(
            List<CheckoutItemSnapshotResponse> itemSnapshots,
            int totalQuantity,
            BigDecimal subtotal,
            BigDecimal shippingFee,
            BigDecimal discountAmount,
            BigDecimal totalAmount
    ) {}
}
