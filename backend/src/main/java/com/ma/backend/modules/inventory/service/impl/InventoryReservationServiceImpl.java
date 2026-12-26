package com.ma.backend.modules.inventory.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.catalog.repository.ProductVariantRepository;
import com.ma.backend.modules.inventory.dto.InventoryReservationSummary;
import com.ma.backend.modules.inventory.dto.ReservationItemCommand;
import com.ma.backend.modules.inventory.entity.InventoryReservation;
import com.ma.backend.modules.inventory.enums.ReservationStatus;
import com.ma.backend.modules.inventory.repository.InventoryReservationRepository;
import com.ma.backend.modules.inventory.service.InventoryReservationService;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InventoryReservationServiceImpl implements InventoryReservationService {

    private static final int MAX_REASON_LENGTH = 255;

    private final InventoryReservationRepository reservationRepository;
    private final ProductVariantRepository productVariantRepository;
    private final UserRepository userRepository;

    @Override
    @Transactional
    public List<InventoryReservationSummary> reserveStock(
            String reservationKey,
            UUID userId,
            UUID orderId,
            List<ReservationItemCommand> items,
            Duration ttl
    ) {
        if (!StringUtils.hasText(reservationKey)) {
            throw new BadRequestException("Reservation key is required.");
        }
        if (userId == null) {
            throw new BadRequestException("User ID is required for inventory reservation.");
        }
        if (items == null || items.isEmpty()) {
            throw new BadRequestException("At least one item is required for inventory reservation.");
        }

        Duration effectiveTtl = (ttl == null) ? DEFAULT_RESERVATION_TTL : ttl;
        if (effectiveTtl.isZero() || effectiveTtl.isNegative()) {
            throw new BadRequestException("Reservation TTL must be positive.");
        }

        String normalizedKey = reservationKey.trim();

        // Sort variant IDs deterministically by unsigned UUID representation so concurrent transactions lock in identical order.
        Map<UUID, Integer> requestedByVariant = new TreeMap<>(Comparator.comparing(UUID::toString));
        for (ReservationItemCommand item : items) {
            if (item == null || item.variantId() == null || item.quantity() <= 0) {
                throw new BadRequestException("Each reservation item requires a variant ID and positive quantity.");
            }
            requestedByVariant.merge(item.variantId(), item.quantity(), Integer::sum);
        }

        List<InventoryReservation> existing = reservationRepository.findByReservationKeyForUpdate(normalizedKey);
        if (!existing.isEmpty()) {
            return existing.stream().map(this::toSummary).toList();
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        if (!user.isActive()) {
            throw new UnauthorizedException("User account is inactive.");
        }

        Instant now = Instant.now();
        Instant expiresAt = now.plus(effectiveTtl);
        List<InventoryReservation> created = new ArrayList<>(requestedByVariant.size());

        for (Map.Entry<UUID, Integer> entry : requestedByVariant.entrySet()) {
            UUID variantId = entry.getKey();
            int qty = entry.getValue();

            ProductVariant variant = productVariantRepository.findByIdForUpdate(variantId)
                    .orElseThrow(() -> new ResourceNotFoundException("Product variant not found."));
            ensureVariantAvailable(variant);

            int currentStock = variant.getStockQuantity() != null ? variant.getStockQuantity() : 0;
            if (currentStock < qty) {
                throw new ConflictException("Insufficient stock for variant SKU " + variant.getSku());
            }

            variant.setStockQuantity(currentStock - qty);
            productVariantRepository.save(variant);

            InventoryReservation reservation = new InventoryReservation();
            reservation.setReservationKey(normalizedKey);
            reservation.setOrderId(orderId);
            reservation.setUser(user);
            reservation.setVariant(variant);
            reservation.setQuantity(qty);
            reservation.setStatus(ReservationStatus.ACTIVE);
            reservation.setExpiresAt(expiresAt);
            created.add(reservation);
        }

        return reservationRepository.saveAll(created).stream()
                .map(this::toSummary)
                .toList();
    }

    @Override
    @Transactional
    public List<InventoryReservationSummary> attachOrder(String reservationKey, UUID orderId) {
        if (!StringUtils.hasText(reservationKey) || orderId == null) {
            throw new BadRequestException("Reservation key and order ID are required.");
        }
        List<InventoryReservation> reservations =
                reservationRepository.findByReservationKeyForUpdate(reservationKey.trim());
        if (reservations.isEmpty()) {
            throw new ResourceNotFoundException("Inventory reservation not found.");
        }
        reservations.forEach(r -> r.setOrderId(orderId));
        return reservationRepository.saveAll(reservations).stream()
                .map(this::toSummary)
                .toList();
    }

    @Override
    @Transactional
    public List<InventoryReservationSummary> consumeReservations(String reservationKey) {
        if (!StringUtils.hasText(reservationKey)) {
            throw new BadRequestException("Reservation key is required.");
        }
        List<InventoryReservation> reservations =
                reservationRepository.findByReservationKeyForUpdate(reservationKey.trim());
        Instant now = Instant.now();
        if (reservations.stream().anyMatch(r ->
                r.getStatus() == ReservationStatus.ACTIVE && r.getExpiresAt().isBefore(now))) {
            throw new ConflictException("Inventory reservation has expired.");
        }
        return consumeInternal(reservations);
    }

    @Override
    @Transactional
    public List<InventoryReservationSummary> consumeByOrderId(UUID orderId) {
        if (orderId == null) {
            throw new BadRequestException("Order ID is required.");
        }
        List<InventoryReservation> reservations = reservationRepository.findByOrderIdForUpdate(orderId);
        // An overdue order still holds its stock until the expiry worker releases it, so a late payment may use it.
        return consumeInternal(reservations);
    }

    @Override
    @Transactional
    public List<InventoryReservationSummary> releaseReservations(String reservationKey, String reason) {
        if (!StringUtils.hasText(reservationKey)) {
            throw new BadRequestException("Reservation key is required.");
        }
        List<InventoryReservation> reservations =
                reservationRepository.findByReservationKeyForUpdate(reservationKey.trim());
        return releaseInternal(reservations, reason, ReservationStatus.RELEASED);
    }

    @Override
    @Transactional
    public List<InventoryReservationSummary> releaseByOrderId(UUID orderId, String reason) {
        if (orderId == null) {
            throw new BadRequestException("Order ID is required.");
        }
        List<InventoryReservation> reservations = reservationRepository.findByOrderIdForUpdate(orderId);
        return releaseInternal(reservations, reason, ReservationStatus.RELEASED);
    }

    @Override
    @Transactional
    public List<InventoryReservationSummary> expireByOrderId(UUID orderId, String reason) {
        if (orderId == null) {
            throw new BadRequestException("Order ID is required.");
        }
        List<InventoryReservation> reservations = reservationRepository.findByOrderIdForUpdate(orderId);
        return releaseInternal(reservations, reason, ReservationStatus.EXPIRED);
    }

    @Override
    @Transactional
    public int expireOverdueReservations() {
        Instant now = Instant.now();
        List<InventoryReservation> overdue = reservationRepository.findExpiredActiveForUpdate(now);
        return expireReservationsBatch(overdue, now);
    }

    @Override
    @Transactional
    public int expireOverdueOrphanReservations(Instant cutoff) {
        Instant effectiveCutoff = cutoff != null ? cutoff : Instant.now();
        List<InventoryReservation> overdue = reservationRepository.findExpiredOrphanActiveForUpdate(effectiveCutoff);
        return expireReservationsBatch(overdue, Instant.now());
    }

    private int expireReservationsBatch(List<InventoryReservation> overdue, Instant now) {
        if (overdue.isEmpty()) {
            return 0;
        }

        restoreVariantStock(overdue);
        for (InventoryReservation reservation : overdue) {
            reservation.setStatus(ReservationStatus.EXPIRED);
            reservation.setReleasedAt(now);
            reservation.setReleaseReason("Reservation expired");
        }
        reservationRepository.saveAll(overdue);
        return overdue.size();
    }

    @Override
    @Transactional(readOnly = true)
    public List<InventoryReservationSummary> getReservationsByKey(String reservationKey) {
        if (!StringUtils.hasText(reservationKey)) {
            throw new BadRequestException("Reservation key is required.");
        }
        return reservationRepository.findByReservationKeyOrderByVariantIdAsc(reservationKey.trim())
                .stream()
                .map(this::toSummary)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<InventoryReservationSummary> getReservationsByOrderId(UUID orderId) {
        if (orderId == null) {
            throw new BadRequestException("Order ID is required.");
        }
        return reservationRepository.findByOrderIdOrderByVariantIdAsc(orderId)
                .stream()
                .map(this::toSummary)
                .toList();
    }

    private List<InventoryReservationSummary> consumeInternal(List<InventoryReservation> reservations) {
        if (reservations.isEmpty()) {
            throw new ResourceNotFoundException("Inventory reservation not found.");
        }

        boolean allConsumed = reservations.stream()
                .allMatch(r -> r.getStatus() == ReservationStatus.CONSUMED);
        if (allConsumed) {
            return reservations.stream().map(this::toSummary).toList();
        }

        Instant now = Instant.now();
        for (InventoryReservation reservation : reservations) {
            if (reservation.getStatus() == ReservationStatus.RELEASED
                    || reservation.getStatus() == ReservationStatus.EXPIRED) {
                throw new ConflictException("Inventory reservation is no longer active.");
            }
        }

        for (InventoryReservation reservation : reservations) {
            if (reservation.getStatus() == ReservationStatus.ACTIVE) {
                reservation.setStatus(ReservationStatus.CONSUMED);
                reservation.setConsumedAt(now);
            }
        }

        return reservationRepository.saveAll(reservations).stream()
                .map(this::toSummary)
                .toList();
    }

    private List<InventoryReservationSummary> releaseInternal(
            List<InventoryReservation> reservations,
            String reason,
            ReservationStatus targetStatus
    ) {
        if (reservations.isEmpty()) {
            throw new ResourceNotFoundException("Inventory reservation not found.");
        }

        boolean allInactiveReleased = reservations.stream()
                .allMatch(r -> r.getStatus() == ReservationStatus.RELEASED
                        || r.getStatus() == ReservationStatus.EXPIRED);
        if (allInactiveReleased) {
            return reservations.stream().map(this::toSummary).toList();
        }

        boolean anyConsumed = reservations.stream()
                .anyMatch(r -> r.getStatus() == ReservationStatus.CONSUMED);
        if (anyConsumed) {
            throw new ConflictException("Consumed inventory reservation cannot be released.");
        }

        List<InventoryReservation> active = reservations.stream()
                .filter(r -> r.getStatus() == ReservationStatus.ACTIVE)
                .toList();

        restoreVariantStock(active);

        Instant now = Instant.now();
        String sanitizedReason = sanitizeReason(reason);
        for (InventoryReservation reservation : active) {
            reservation.setStatus(targetStatus);
            reservation.setReleasedAt(now);
            reservation.setReleaseReason(sanitizedReason);
        }

        return reservationRepository.saveAll(reservations).stream()
                .map(this::toSummary)
                .toList();
    }

    private void restoreVariantStock(List<InventoryReservation> reservations) {
        Map<UUID, Integer> qtyByVariant = new TreeMap<>(Comparator.comparing(UUID::toString));
        for (InventoryReservation reservation : reservations) {
            qtyByVariant.merge(reservation.getVariant().getId(), reservation.getQuantity(), Integer::sum);
        }

        for (Map.Entry<UUID, Integer> entry : qtyByVariant.entrySet()) {
            ProductVariant variant = productVariantRepository.findByIdForUpdate(entry.getKey())
                    .orElseThrow(() -> new ResourceNotFoundException("Product variant not found."));
            int currentStock = variant.getStockQuantity() != null ? variant.getStockQuantity() : 0;
            variant.setStockQuantity(currentStock + entry.getValue());
            productVariantRepository.save(variant);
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

    private String sanitizeReason(String reason) {
        if (!StringUtils.hasText(reason)) {
            return "Released";
        }
        String cleaned = reason.trim();
        return cleaned.length() <= MAX_REASON_LENGTH ? cleaned : cleaned.substring(0, MAX_REASON_LENGTH);
    }

    private InventoryReservationSummary toSummary(InventoryReservation r) {
        return new InventoryReservationSummary(
                r.getId(),
                r.getReservationKey(),
                r.getOrderId(),
                r.getVariant().getId(),
                r.getQuantity(),
                r.getStatus(),
                r.getExpiresAt(),
                r.getConsumedAt(),
                r.getReleasedAt(),
                r.getReleaseReason()
        );
    }
}
