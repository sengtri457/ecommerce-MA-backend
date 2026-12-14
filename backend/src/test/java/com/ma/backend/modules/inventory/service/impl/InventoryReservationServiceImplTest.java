package com.ma.backend.modules.inventory.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.catalog.repository.ProductVariantRepository;
import com.ma.backend.modules.inventory.dto.InventoryReservationSummary;
import com.ma.backend.modules.inventory.dto.ReservationItemCommand;
import com.ma.backend.modules.inventory.entity.InventoryReservation;
import com.ma.backend.modules.inventory.enums.ReservationStatus;
import com.ma.backend.modules.inventory.repository.InventoryReservationRepository;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryReservationServiceImplTest {

    @Mock
    private InventoryReservationRepository reservationRepository;

    @Mock
    private ProductVariantRepository productVariantRepository;

    @Mock
    private UserRepository userRepository;

    private InventoryReservationServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new InventoryReservationServiceImpl(
                reservationRepository,
                productVariantRepository,
                userRepository
        );
    }

    @Test
    void reserveStockLocksVariantsInDeterministicOrderAndDeductsStock() {
        UUID userId = UUID.randomUUID();
        UUID smallerId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID largerId = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");

        User user = activeUser(userId);
        Product product = activeProduct(1);
        ProductVariant vSmall = activeVariant(smallerId, product, "SKU-1", 10);
        ProductVariant vLarge = activeVariant(largerId, product, "SKU-2", 8);

        when(reservationRepository.findByReservationKeyForUpdate("key-1")).thenReturn(List.of());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(productVariantRepository.findByIdForUpdate(smallerId)).thenReturn(Optional.of(vSmall));
        when(productVariantRepository.findByIdForUpdate(largerId)).thenReturn(Optional.of(vLarge));
        when(productVariantRepository.save(any(ProductVariant.class))).thenAnswer(inv -> inv.getArgument(0));
        when(reservationRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        List<InventoryReservationSummary> result = service.reserveStock(
                "key-1",
                userId,
                null,
                List.of(new ReservationItemCommand(largerId, 3), new ReservationItemCommand(smallerId, 2)),
                Duration.ofMinutes(15)
        );

        InOrder order = inOrder(productVariantRepository);
        order.verify(productVariantRepository).findByIdForUpdate(smallerId);
        order.verify(productVariantRepository).findByIdForUpdate(largerId);

        assertEquals(2, result.size());
        assertEquals(8, vSmall.getStockQuantity());
        assertEquals(5, vLarge.getStockQuantity());
        assertEquals(ReservationStatus.ACTIVE, result.getFirst().status());
    }

    @Test
    void reserveStockIsIdempotentForExistingKey() {
        UUID userId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        ProductVariant variant = activeVariant(variantId, activeProduct(2), "SKU-3", 4);

        InventoryReservation existing = new InventoryReservation();
        existing.setId(UUID.randomUUID());
        existing.setReservationKey("idem-key");
        existing.setUser(activeUser(userId));
        existing.setVariant(variant);
        existing.setQuantity(2);
        existing.setStatus(ReservationStatus.ACTIVE);
        existing.setExpiresAt(Instant.now().plusSeconds(600));

        when(reservationRepository.findByReservationKeyForUpdate("idem-key")).thenReturn(List.of(existing));

        List<InventoryReservationSummary> result = service.reserveStock(
                "idem-key",
                userId,
                null,
                List.of(new ReservationItemCommand(variantId, 2)),
                Duration.ofMinutes(15)
        );

        assertEquals(1, result.size());
        assertEquals(2, result.getFirst().quantity());
        verify(productVariantRepository, never()).findByIdForUpdate(any());
        verify(reservationRepository, never()).saveAll(anyList());
    }

    @Test
    void reserveStockRejectsInsufficientStockAndUnavailableVariants() {
        UUID userId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        User user = activeUser(userId);
        Product product = activeProduct(3);
        ProductVariant lowStock = activeVariant(variantId, product, "SKU-LOW", 1);

        when(reservationRepository.findByReservationKeyForUpdate("k-low")).thenReturn(List.of());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(productVariantRepository.findByIdForUpdate(variantId)).thenReturn(Optional.of(lowStock));

        assertThrows(ConflictException.class, () -> service.reserveStock(
                "k-low",
                userId,
                null,
                List.of(new ReservationItemCommand(variantId, 2)),
                Duration.ofMinutes(15)
        ));
        verify(reservationRepository, never()).saveAll(anyList());

        ProductVariant inactiveVariant = activeVariant(variantId, product, "SKU-OFF", 10);
        inactiveVariant.setIsActive(false);
        when(reservationRepository.findByReservationKeyForUpdate("k-off")).thenReturn(List.of());
        when(productVariantRepository.findByIdForUpdate(variantId)).thenReturn(Optional.of(inactiveVariant));

        assertThrows(BadRequestException.class, () -> service.reserveStock(
                "k-off",
                userId,
                null,
                List.of(new ReservationItemCommand(variantId, 1)),
                Duration.ofMinutes(15)
        ));
    }

    @Test
    void consumeReservationsIsIdempotentAndRejectsExpiredOrReleased() {
        UUID variantId = UUID.randomUUID();
        ProductVariant variant = activeVariant(variantId, activeProduct(4), "SKU-4", 5);

        InventoryReservation active = new InventoryReservation();
        active.setId(UUID.randomUUID());
        active.setReservationKey("k-consume");
        active.setVariant(variant);
        active.setQuantity(2);
        active.setStatus(ReservationStatus.ACTIVE);
        active.setExpiresAt(Instant.now().plusSeconds(300));

        when(reservationRepository.findByReservationKeyForUpdate("k-consume")).thenReturn(List.of(active));
        when(reservationRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        List<InventoryReservationSummary> first = service.consumeReservations("k-consume");
        assertEquals(ReservationStatus.CONSUMED, first.getFirst().status());
        assertNotNull(first.getFirst().consumedAt());

        List<InventoryReservationSummary> second = service.consumeReservations("k-consume");
        assertEquals(ReservationStatus.CONSUMED, second.getFirst().status());
        verify(reservationRepository).saveAll(anyList());

        InventoryReservation overdue = new InventoryReservation();
        overdue.setReservationKey("k-expired");
        overdue.setVariant(variant);
        overdue.setQuantity(1);
        overdue.setStatus(ReservationStatus.ACTIVE);
        overdue.setExpiresAt(Instant.now().minusSeconds(10));
        when(reservationRepository.findByReservationKeyForUpdate("k-expired")).thenReturn(List.of(overdue));

        assertThrows(ConflictException.class, () -> service.consumeReservations("k-expired"));
    }

    @Test
    void releaseAndExpireRestoreStockOnceAndRejectConsumed() {
        UUID variantId = UUID.randomUUID();
        ProductVariant variant = activeVariant(variantId, activeProduct(5), "SKU-5", 3);

        InventoryReservation active = new InventoryReservation();
        active.setId(UUID.randomUUID());
        active.setReservationKey("k-rel");
        active.setVariant(variant);
        active.setQuantity(2);
        active.setStatus(ReservationStatus.ACTIVE);
        active.setExpiresAt(Instant.now().plusSeconds(300));

        when(reservationRepository.findByReservationKeyForUpdate("k-rel")).thenReturn(List.of(active));
        when(productVariantRepository.findByIdForUpdate(variantId)).thenReturn(Optional.of(variant));
        when(productVariantRepository.save(any(ProductVariant.class))).thenAnswer(inv -> inv.getArgument(0));
        when(reservationRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        List<InventoryReservationSummary> released = service.releaseReservations("k-rel", "Payment cancelled");
        assertEquals(5, variant.getStockQuantity());
        assertEquals(ReservationStatus.RELEASED, released.getFirst().status());

        List<InventoryReservationSummary> repeatRelease = service.releaseReservations("k-rel", "Payment cancelled");
        assertEquals(5, variant.getStockQuantity());
        assertEquals(ReservationStatus.RELEASED, repeatRelease.getFirst().status());

        InventoryReservation consumed = new InventoryReservation();
        consumed.setReservationKey("k-consumed");
        consumed.setVariant(variant);
        consumed.setQuantity(1);
        consumed.setStatus(ReservationStatus.CONSUMED);
        when(reservationRepository.findByReservationKeyForUpdate("k-consumed")).thenReturn(List.of(consumed));

        assertThrows(ConflictException.class, () -> service.releaseReservations("k-consumed", "Too late"));
    }

    @Test
    void expireOverdueOrphanReservationsUsesCutoffAndRestoresStock() {
        UUID variantId = UUID.randomUUID();
        ProductVariant variant = activeVariant(variantId, activeProduct(6), "SKU-6", 2);
        Instant cutoff = Instant.parse("2026-12-14T10:00:00Z");

        InventoryReservation orphan = new InventoryReservation();
        orphan.setId(UUID.randomUUID());
        orphan.setReservationKey("orphan-1");
        orphan.setOrderId(null);
        orphan.setVariant(variant);
        orphan.setQuantity(3);
        orphan.setStatus(ReservationStatus.ACTIVE);
        orphan.setExpiresAt(cutoff.minusSeconds(60));

        when(reservationRepository.findExpiredOrphanActiveForUpdate(cutoff)).thenReturn(List.of(orphan));
        when(productVariantRepository.findByIdForUpdate(variantId)).thenReturn(Optional.of(variant));
        when(productVariantRepository.save(any(ProductVariant.class))).thenAnswer(inv -> inv.getArgument(0));
        when(reservationRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        int expired = service.expireOverdueOrphanReservations(cutoff);

        assertEquals(1, expired);
        assertEquals(5, variant.getStockQuantity());
        assertEquals(ReservationStatus.EXPIRED, orphan.getStatus());
        verify(reservationRepository).findExpiredOrphanActiveForUpdate(cutoff);
    }

    private User activeUser(UUID id) {
        User u = new User();
        u.setId(id);
        u.setEmail("buyer@test.com");
        u.setRole(Role.ROLE_CUSTOMER);
        u.setActive(true);
        return u;
    }

    private Product activeProduct(Integer id) {
        Product p = new Product();
        p.setId(id);
        p.setUuidId(UUID.randomUUID());
        p.setTitle("Wool Coat");
        p.setBrand("MA");
        p.setIsActive(true);
        p.setDeletedAt(null);
        return p;
    }

    private ProductVariant activeVariant(UUID id, Product product, String sku, int stock) {
        ProductVariant v = new ProductVariant();
        v.setId(id);
        v.setProduct(product);
        v.setSku(sku);
        v.setColorName("Noir");
        v.setColorHex("#111111");
        v.setSize("M");
        v.setStockQuantity(stock);
        v.setIsActive(true);
        v.setDeletedAt(null);
        return v;
    }
}
