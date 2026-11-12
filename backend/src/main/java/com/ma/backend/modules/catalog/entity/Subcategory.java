package com.ma.backend.modules.catalog.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Entity
@Table(
        name = "subcategories",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uq_subcategories_category_slug",
                        columnNames = {"category_id", "slug"}
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
public class Subcategory {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(nullable = false, length = 100)
    private String slug;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "icon_url", columnDefinition = "TEXT")
    private String iconUrl;
}
