package com.ma.backend.modules.recommendation;

import com.ma.backend.modules.recommendation.repository.RecommendationQueryRepository;
import com.ma.backend.modules.recommendation.repository.RecommendationQueryRepository.ProductMeta;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("postgres")
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class RecommendationPostgresIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private RecommendationQueryRepository recommendationQueryRepository;

    @Test
    void v110TablesHaveRlsEnabledAndNativeUpsertPruneAndScoringQueriesSucceedOnPostgres() {
        Boolean viewsRls = jdbcTemplate.queryForObject(
                "SELECT relrowsecurity FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace "
                        + "WHERE n.nspname = 'public' AND c.relname = 'user_product_views'",
                Boolean.class
        );
        Boolean eventsRls = jdbcTemplate.queryForObject(
                "SELECT relrowsecurity FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace "
                        + "WHERE n.nspname = 'public' AND c.relname = 'recommendation_events'",
                Boolean.class
        );
        assertEquals(Boolean.TRUE, viewsRls);
        assertEquals(Boolean.TRUE, eventsRls);

        UUID userId = UUID.randomUUID();
        UUID deptId = UUID.randomUUID();
        UUID catId = UUID.randomUUID();
        UUID subcatId = UUID.randomUUID();

        jdbcTemplate.update(
                "INSERT INTO users (id, email, full_name, role, is_active) VALUES (?, ?, 'Rec PG Test', 'ROLE_CUSTOMER', TRUE)",
                userId, "rec-pg-" + userId + "@example.com"
        );
        jdbcTemplate.update(
                "INSERT INTO departments (id, slug, name, display_order) VALUES (?, ?, 'PG Dept', 99)",
                deptId, "pg-dept-" + deptId.toString().substring(0, 8)
        );
        jdbcTemplate.update(
                "INSERT INTO categories (id, department_id, slug, name, display_order) VALUES (?, ?, ?, 'PG Cat', 1)",
                catId, deptId, "pg-cat-" + catId.toString().substring(0, 8)
        );
        jdbcTemplate.update(
                "INSERT INTO subcategories (id, category_id, slug, name) VALUES (?, ?, ?, 'PG Subcat')",
                subcatId, catId, "pg-sub-" + subcatId.toString().substring(0, 8)
        );

        Integer p1 = insertTestProduct(subcatId, "PG Coat 1");
        Integer p2 = insertTestProduct(subcatId, "PG Coat 2");
        Integer p3 = insertTestProduct(subcatId, "PG Coat 3");

        recommendationQueryRepository.upsertProductView(userId, p1);
        recommendationQueryRepository.upsertProductView(userId, p1);
        recommendationQueryRepository.upsertProductView(userId, p2);
        recommendationQueryRepository.upsertProductView(userId, p3);

        Integer p1Views = jdbcTemplate.queryForObject(
                "SELECT view_count FROM user_product_views WHERE user_id = ? AND product_id = ?",
                Integer.class,
                userId,
                p1
        );
        assertEquals(2, p1Views);

        int pruned = recommendationQueryRepository.pruneOldViews(userId, 2);
        assertEquals(1, pruned);

        ProductMeta sourceMeta = recommendationQueryRepository.findActiveProductMeta(p1).orElseThrow();
        assertTrue(!recommendationQueryRepository.findSimilarCandidates(sourceMeta, 10).isEmpty());
        assertTrue(!recommendationQueryRepository.findTrendingCandidates(deptId, 10).isEmpty());
        assertTrue(!recommendationQueryRepository.findEligibleForYouCandidates(deptId, List.of(p1), 10).isEmpty());
        assertTrue(!recommendationQueryRepository.findBagCrossSellCandidates(List.of(p1), 10).isEmpty());
        assertTrue(recommendationQueryRepository
                .findRecentlyPurchasedProductIds(userId, Instant.now().minus(Duration.ofDays(30)))
                .isEmpty());
    }

    private Integer insertTestProduct(UUID subcatId, String title) {
        Integer productId = jdbcTemplate.queryForObject("""
                INSERT INTO products (uuid_id, subcategory_id, title, brand, base_price, original_price,
                                      discount_percent, rating, review_count, is_new, is_featured, is_active)
                VALUES (?, ?, ?, 'MA PG', 100.00, 100.00, 0, 4.8, 1, TRUE, TRUE, TRUE)
                RETURNING id
                """, Integer.class, UUID.randomUUID(), subcatId, title);
        jdbcTemplate.update("""
                INSERT INTO product_variants (id, product_id, sku, color_name, color_hex, size, stock_quantity, is_active)
                VALUES (?, ?, ?, 'Black', '#000000', 'M', 5, TRUE)
                """, UUID.randomUUID(), productId, "PG-SKU-" + productId + "-" + UUID.randomUUID().toString().substring(0, 6));
        return productId;
    }
}
