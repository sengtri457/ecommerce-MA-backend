package com.ma.backend.modules.inventory.repository;

import com.ma.backend.modules.inventory.entity.InventoryReservation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface InventoryReservationRepository extends JpaRepository<InventoryReservation, UUID> {

    List<InventoryReservation> findByReservationKeyOrderByVariantIdAsc(String reservationKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM InventoryReservation r WHERE r.reservationKey = :reservationKey ORDER BY r.variant.id ASC")
    List<InventoryReservation> findByReservationKeyForUpdate(@Param("reservationKey") String reservationKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM InventoryReservation r WHERE r.orderId = :orderId ORDER BY r.variant.id ASC")
    List<InventoryReservation> findByOrderIdForUpdate(@Param("orderId") UUID orderId);

    List<InventoryReservation> findByOrderIdOrderByVariantIdAsc(UUID orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r FROM InventoryReservation r
            WHERE r.status = com.ma.backend.modules.inventory.enums.ReservationStatus.ACTIVE
              AND r.expiresAt < :now
            ORDER BY r.variant.id ASC
            """)
    List<InventoryReservation> findExpiredActiveForUpdate(@Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r FROM InventoryReservation r
            WHERE r.status = com.ma.backend.modules.inventory.enums.ReservationStatus.ACTIVE
              AND r.orderId IS NULL
              AND r.expiresAt < :cutoff
            ORDER BY r.variant.id ASC
            """)
    List<InventoryReservation> findExpiredOrphanActiveForUpdate(@Param("cutoff") Instant cutoff);
}
