package com.ma.backend.modules.cms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "store_settings")
@Getter
@Setter
@NoArgsConstructor
public class StoreSettings {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "store_name", nullable = false, length = 100)
    private String storeName = "MA Atelier";

    @Column(name = "support_email", nullable = false, length = 150)
    private String supportEmail = "contact@ma-atelier.com";

    @Column(name = "support_phone", nullable = false, length = 30)
    private String supportPhone = "+855 23 999 888";

    @Column(nullable = false, length = 3)
    private String currency = "USD";

    @Column(name = "exchange_rate_khr", nullable = false, precision = 8, scale = 2)
    private BigDecimal exchangeRateKhr = new BigDecimal("4100.00");

    @Column(name = "vat_number", length = 50)
    private String vatNumber;

    @Column(name = "auto_assign_couriers", nullable = false)
    private boolean autoAssignCouriers = true;

    @Column(name = "bakong_khqr_enabled", nullable = false)
    private boolean bakongKhqrEnabled = true;

    @Column(name = "cash_on_delivery_enabled", nullable = false)
    private boolean cashOnDeliveryEnabled = true;

    @Column(name = "default_payment_method", nullable = false, length = 50)
    private String defaultPaymentMethod = "BAKONG_KHQR";

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    @PreUpdate
    protected void touchUpdatedAt() {
        updatedAt = Instant.now();
    }
}
