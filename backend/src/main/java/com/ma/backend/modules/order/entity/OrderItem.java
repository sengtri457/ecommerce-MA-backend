package com.ma.backend.modules.order.entity;

import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "order_items")
@Getter
@Setter
@NoArgsConstructor
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "variant_id", nullable = false)
    private ProductVariant variant;

    @Column(name = "snapshot_title", nullable = false, length = 255)
    private String snapshotTitle;

    @Column(name = "snapshot_brand", nullable = false, length = 100)
    private String snapshotBrand;

    @Column(name = "snapshot_color", nullable = false, length = 50)
    private String snapshotColor;

    @Column(name = "snapshot_size", nullable = false, length = 20)
    private String snapshotSize;

    @Column(name = "snapshot_unit_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal snapshotUnitPrice;

    @Column(nullable = false)
    private Integer quantity;

    @Column(name = "snapshot_image_url", columnDefinition = "TEXT")
    private String snapshotImageUrl;
}
