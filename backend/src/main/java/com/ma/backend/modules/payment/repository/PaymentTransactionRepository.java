package com.ma.backend.modules.payment.repository;

import com.ma.backend.modules.payment.entity.PaymentTransaction;
import com.ma.backend.modules.payment.enums.PaymentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentTransactionRepository
        extends JpaRepository<PaymentTransaction, UUID>, JpaSpecificationExecutor<PaymentTransaction> {

    Optional<PaymentTransaction> findFirstByOrderIdOrderByCreatedAtDesc(UUID orderId);

    Optional<PaymentTransaction> findByOrderIdAndStatus(UUID orderId, PaymentStatus status);

    Optional<PaymentTransaction> findByProviderTransactionId(String providerTransactionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PaymentTransaction p WHERE p.order.id = :orderId ORDER BY p.createdAt DESC")
    List<PaymentTransaction> findByOrderIdForUpdate(@Param("orderId") UUID orderId);
}
