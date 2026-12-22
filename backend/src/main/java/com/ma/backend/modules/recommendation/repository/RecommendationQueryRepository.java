package com.ma.backend.modules.recommendation.repository;

import com.ma.backend.modules.recommendation.config.RecommendationCacheConfig;
import com.ma.backend.modules.recommendation.config.RecommendationProperties;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
public class RecommendationQueryRepository {

    private static final String PAID_ORDER_STATUSES =
            "('PAID', 'PROCESSING', 'READY_FOR_PICKUP', 'DISPATCHED', 'OUT_FOR_DELIVERY', 'DELIVERED')";
    private static final String CANCELLED_OR_REFUNDED_STATUSES =
            "('CANCELLED', 'REFUNDED')";

    private static final String ELIGIBLE_PRODUCT_PREDICATE = """
            p.is_active = TRUE
            AND p.deleted_at IS NULL
            AND EXISTS (
                SELECT 1
                FROM product_variants pv
                WHERE pv.product_id = p.id
                  AND pv.is_active = TRUE
                  AND pv.deleted_at IS NULL
                  AND pv.stock_quantity > 0
            )
            """;

    private static final String PRODUCT_META_COLUMNS = """
            p.id AS product_id,
            s.id AS subcategory_id,
            s.name AS subcategory_name,
            c.id AS category_id,
            c.name AS category_name,
            c.department_id AS department_id,
            p.brand AS brand,
            p.base_price AS base_price,
            p.rating AS rating,
            p.is_featured AS is_featured,
            p.created_at AS created_at
            """;

    private static final String PRODUCT_TAXONOMY_JOINS = """
            FROM products p
            JOIN subcategories s ON s.id = p.subcategory_id
            JOIN categories c ON c.id = s.category_id
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final DataSource dataSource;
    private final RecommendationProperties properties;
    private volatile Boolean postgreSql;

    public RecommendationQueryRepository(
            NamedParameterJdbcTemplate jdbcTemplate,
            DataSource dataSource,
            RecommendationProperties properties
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.dataSource = dataSource;
        this.properties = properties;
    }

    public Optional<ProductMeta> findActiveProductMeta(Integer productId) {
        if (productId == null) {
            return Optional.empty();
        }
        String sql = "SELECT " + PRODUCT_META_COLUMNS + " "
                + PRODUCT_TAXONOMY_JOINS
                + " WHERE p.id = :productId AND p.is_active = TRUE AND p.deleted_at IS NULL";
        List<ProductMeta> rows = jdbcTemplate.query(
                sql,
                new MapSqlParameterSource("productId", productId),
                PRODUCT_META_MAPPER
        );
        return rows.stream().findFirst();
    }

    public List<ProductMeta> findActiveProductMetaByIds(Collection<Integer> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return List.of();
        }
        String sql = "SELECT " + PRODUCT_META_COLUMNS + " "
                + PRODUCT_TAXONOMY_JOINS
                + " WHERE p.id IN (:productIds) AND p.is_active = TRUE AND p.deleted_at IS NULL";
        return jdbcTemplate.query(
                sql,
                new MapSqlParameterSource("productIds", productIds),
                PRODUCT_META_MAPPER
        );
    }

    public List<CandidateProduct> findSimilarCandidates(ProductMeta source, int maxCandidates) {
        if (source == null || maxCandidates <= 0) {
            return List.of();
        }
        String sql = "SELECT " + PRODUCT_META_COLUMNS + ", "
                + "COALESCE(cp.co_purchase_count, 0) AS co_purchase_count, "
                + "0 AS sales_30d "
                + PRODUCT_TAXONOMY_JOINS
                + """
                LEFT JOIN (
                    SELECT oi2.product_id AS product_id, COUNT(DISTINCT oi1.order_id) AS co_purchase_count
                    FROM order_items oi1
                    JOIN order_items oi2 ON oi2.order_id = oi1.order_id AND oi2.product_id <> oi1.product_id
                    JOIN orders o ON o.id = oi1.order_id
                    WHERE oi1.product_id = :sourceProductId
                      AND o.status IN %s
                    GROUP BY oi2.product_id
                ) cp ON cp.product_id = p.id
                WHERE p.id <> :sourceProductId
                  AND %s
                ORDER BY
                    CASE
                        WHEN s.id = :subcategoryId THEN 3
                        WHEN c.id = :categoryId THEN 2
                        WHEN c.department_id = :departmentId THEN 1
                        ELSE 0
                    END DESC,
                    COALESCE(cp.co_purchase_count, 0) DESC,
                    CASE WHEN LOWER(TRIM(p.brand)) = :normalizedBrand THEN 1 ELSE 0 END DESC,
                    p.is_featured DESC,
                    p.rating DESC,
                    p.created_at DESC,
                    p.id ASC
                LIMIT :maxCandidates
                """.formatted(PAID_ORDER_STATUSES, ELIGIBLE_PRODUCT_PREDICATE);

        String normalizedBrand = source.brand() == null
                ? ""
                : source.brand().trim().toLowerCase(Locale.ROOT);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("sourceProductId", source.productId())
                .addValue("subcategoryId", source.subcategoryId())
                .addValue("categoryId", source.categoryId())
                .addValue("departmentId", source.departmentId())
                .addValue("normalizedBrand", normalizedBrand)
                .addValue("maxCandidates", maxCandidates);
        return jdbcTemplate.query(sql, params, CANDIDATE_MAPPER);
    }

    @Cacheable(
            cacheNames = RecommendationCacheConfig.TRENDING_FALLBACK_CACHE,
            key = "(#departmentId != null ? #departmentId.toString() : 'all') + ':' + #limit"
    )
    public List<CandidateProduct> findTrendingCandidates(UUID departmentId, int limit) {
        if (limit <= 0) {
            return List.of();
        }
        StringBuilder sql = new StringBuilder();
        sql.append("SELECT ").append(PRODUCT_META_COLUMNS)
                .append(", 0 AS co_purchase_count")
                .append(", COALESCE(sales.sales_30d, 0) AS sales_30d ")
                .append(PRODUCT_TAXONOMY_JOINS)
                .append("LEFT JOIN (")
                .append("SELECT oi.product_id, SUM(oi.quantity) AS sales_30d ")
                .append("FROM order_items oi ")
                .append("JOIN orders o ON o.id = oi.order_id ")
                .append("WHERE o.status IN ").append(PAID_ORDER_STATUSES).append(" ")
                .append("AND o.created_at >= :since30d ")
                .append("GROUP BY oi.product_id")
                .append(") sales ON sales.product_id = p.id ")
                .append("WHERE ").append(ELIGIBLE_PRODUCT_PREDICATE);

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("since30d", Timestamp.from(Instant.now().minus(Duration.ofDays(properties.getSalesWindowDays()))))
                .addValue("limit", limit);

        if (departmentId != null) {
            sql.append(" AND c.department_id = :departmentId");
            params.addValue("departmentId", departmentId);
        }

        sql.append(" ORDER BY COALESCE(sales.sales_30d, 0) DESC, p.is_featured DESC, p.rating DESC, p.created_at DESC, p.id ASC")
                .append(" LIMIT :limit");

        return jdbcTemplate.query(sql.toString(), params, CANDIDATE_MAPPER);
    }

    public List<CandidateProduct> findEligibleForYouCandidates(
            UUID departmentId,
            Collection<Integer> excludeIds,
            int maxCandidates
    ) {
        if (maxCandidates <= 0) {
            return List.of();
        }
        StringBuilder sql = new StringBuilder();
        sql.append("SELECT ").append(PRODUCT_META_COLUMNS)
                .append(", 0 AS co_purchase_count")
                .append(", COALESCE(sales.sales_30d, 0) AS sales_30d ")
                .append(PRODUCT_TAXONOMY_JOINS)
                .append("LEFT JOIN (")
                .append("SELECT oi.product_id, SUM(oi.quantity) AS sales_30d ")
                .append("FROM order_items oi ")
                .append("JOIN orders o ON o.id = oi.order_id ")
                .append("WHERE o.status IN ").append(PAID_ORDER_STATUSES).append(" ")
                .append("AND o.created_at >= :since30d ")
                .append("GROUP BY oi.product_id")
                .append(") sales ON sales.product_id = p.id ")
                .append("WHERE ").append(ELIGIBLE_PRODUCT_PREDICATE);

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("since30d", Timestamp.from(Instant.now().minus(Duration.ofDays(properties.getSalesWindowDays()))))
                .addValue("maxCandidates", maxCandidates);

        if (departmentId != null) {
            sql.append(" AND c.department_id = :departmentId");
            params.addValue("departmentId", departmentId);
        }
        if (excludeIds != null && !excludeIds.isEmpty()) {
            sql.append(" AND p.id NOT IN (:excludeIds)");
            params.addValue("excludeIds", excludeIds);
        }

        sql.append(" ORDER BY COALESCE(sales.sales_30d, 0) DESC, p.is_featured DESC, p.rating DESC, p.created_at DESC, p.id ASC")
                .append(" LIMIT :maxCandidates");

        return jdbcTemplate.query(sql.toString(), params, CANDIDATE_MAPPER);
    }

    public List<UserSignalRow> findRecentOrderSignals(UUID userId, Instant since, int limit) {
        if (userId == null || limit <= 0) {
            return List.of();
        }
        String sql = "SELECT " + PRODUCT_META_COLUMNS + ", MAX(o.created_at) AS signal_at "
                + """
                FROM order_items oi
                JOIN orders o ON o.id = oi.order_id
                JOIN products p ON p.id = oi.product_id
                JOIN subcategories s ON s.id = p.subcategory_id
                JOIN categories c ON c.id = s.category_id
                WHERE o.customer_id = :userId
                  AND o.status IN %s
                  AND o.created_at >= :since
                  AND p.is_active = TRUE
                  AND p.deleted_at IS NULL
                GROUP BY p.id, s.id, s.name, c.id, c.name, c.department_id, p.brand, p.base_price, p.rating, p.is_featured, p.created_at
                ORDER BY MAX(o.created_at) DESC, p.id ASC
                LIMIT :limit
                """.formatted(PAID_ORDER_STATUSES);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("since", Timestamp.from(since))
                .addValue("limit", limit);
        return jdbcTemplate.query(sql, params, USER_SIGNAL_MAPPER);
    }

    public List<CartSignalRow> findUserCartSignals(UUID userId) {
        if (userId == null) {
            return List.of();
        }
        String sql = "SELECT " + PRODUCT_META_COLUMNS + ", "
                + """
                COALESCE(pv.price_override, p.base_price) AS unit_price,
                ci.quantity AS quantity,
                ci.is_selected AS is_selected,
                ci.updated_at AS signal_at
                FROM user_cart_items ci
                JOIN product_variants pv ON pv.id = ci.variant_id
                JOIN products p ON p.id = pv.product_id
                JOIN subcategories s ON s.id = p.subcategory_id
                JOIN categories c ON c.id = s.category_id
                WHERE ci.user_id = :userId
                  AND pv.is_active = TRUE
                  AND pv.deleted_at IS NULL
                  AND p.is_active = TRUE
                  AND p.deleted_at IS NULL
                ORDER BY ci.updated_at DESC, ci.id ASC
                """;
        return jdbcTemplate.query(sql, new MapSqlParameterSource("userId", userId), CART_SIGNAL_MAPPER);
    }

    public List<UserSignalRow> findWishlistSignals(UUID userId, Instant since, int limit) {
        if (userId == null || limit <= 0) {
            return List.of();
        }
        String sql = "SELECT " + PRODUCT_META_COLUMNS + ", w.created_at AS signal_at "
                + """
                FROM user_wishlist w
                JOIN products p ON p.id = w.product_id
                JOIN subcategories s ON s.id = p.subcategory_id
                JOIN categories c ON c.id = s.category_id
                WHERE w.user_id = :userId
                  AND w.created_at >= :since
                  AND p.is_active = TRUE
                  AND p.deleted_at IS NULL
                ORDER BY w.created_at DESC, p.id ASC
                LIMIT :limit
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("since", Timestamp.from(since))
                .addValue("limit", limit);
        return jdbcTemplate.query(sql, params, USER_SIGNAL_MAPPER);
    }

    public List<UserSignalRow> findProductViewSignals(UUID userId, Instant since, int limit) {
        if (userId == null || limit <= 0) {
            return List.of();
        }
        String sql = "SELECT " + PRODUCT_META_COLUMNS + ", v.last_viewed_at AS signal_at "
                + """
                FROM user_product_views v
                JOIN products p ON p.id = v.product_id
                JOIN subcategories s ON s.id = p.subcategory_id
                JOIN categories c ON c.id = s.category_id
                WHERE v.user_id = :userId
                  AND v.last_viewed_at >= :since
                  AND p.is_active = TRUE
                  AND p.deleted_at IS NULL
                ORDER BY v.last_viewed_at DESC, p.id ASC
                LIMIT :limit
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("since", Timestamp.from(since))
                .addValue("limit", limit);
        return jdbcTemplate.query(sql, params, USER_SIGNAL_MAPPER);
    }

    public Set<Integer> findRecentlyPurchasedProductIds(UUID userId, Instant since) {
        if (userId == null) {
            return Set.of();
        }
        String sql = """
                SELECT DISTINCT oi.product_id
                FROM order_items oi
                JOIN orders o ON o.id = oi.order_id
                WHERE o.customer_id = :userId
                  AND o.status NOT IN %s
                  AND o.created_at >= :since
                """.formatted(CANCELLED_OR_REFUNDED_STATUSES);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("since", Timestamp.from(since));
        return new LinkedHashSet<>(jdbcTemplate.queryForList(sql, params, Integer.class));
    }

    public List<CandidateProduct> findBagCrossSellCandidates(Collection<Integer> seedProductIds, int maxCandidates) {
        if (seedProductIds == null || seedProductIds.isEmpty() || maxCandidates <= 0) {
            return List.of();
        }
        String sql = "SELECT " + PRODUCT_META_COLUMNS + ", "
                + "COALESCE(cp.co_purchase_count, 0) AS co_purchase_count, "
                + "COALESCE(sales.sales_30d, 0) AS sales_30d "
                + PRODUCT_TAXONOMY_JOINS
                + """
                LEFT JOIN (
                    SELECT oi2.product_id AS product_id, COUNT(DISTINCT oi1.order_id) AS co_purchase_count
                    FROM order_items oi1
                    JOIN order_items oi2 ON oi2.order_id = oi1.order_id
                    JOIN orders o ON o.id = oi1.order_id
                    WHERE oi1.product_id IN (:seedProductIds)
                      AND oi2.product_id NOT IN (:seedProductIds)
                      AND o.status IN %s
                    GROUP BY oi2.product_id
                ) cp ON cp.product_id = p.id
                LEFT JOIN (
                    SELECT oi.product_id, SUM(oi.quantity) AS sales_30d
                    FROM order_items oi
                    JOIN orders o ON o.id = oi.order_id
                    WHERE o.status IN %s
                      AND o.created_at >= :since30d
                    GROUP BY oi.product_id
                ) sales ON sales.product_id = p.id
                WHERE p.id NOT IN (:seedProductIds)
                  AND %s
                ORDER BY
                    COALESCE(cp.co_purchase_count, 0) DESC,
                    COALESCE(sales.sales_30d, 0) DESC,
                    p.is_featured DESC,
                    p.rating DESC,
                    p.created_at DESC,
                    p.id ASC
                LIMIT :maxCandidates
                """.formatted(PAID_ORDER_STATUSES, PAID_ORDER_STATUSES, ELIGIBLE_PRODUCT_PREDICATE);

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("seedProductIds", seedProductIds)
                .addValue("since30d", Timestamp.from(Instant.now().minus(Duration.ofDays(properties.getSalesWindowDays()))))
                .addValue("maxCandidates", maxCandidates);
        return jdbcTemplate.query(sql, params, CANDIDATE_MAPPER);
    }

    public void upsertProductView(UUID userId, Integer productId) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("productId", productId);

        if (isPostgreSql()) {
            jdbcTemplate.update("""
                    INSERT INTO user_product_views (user_id, product_id, view_count, last_viewed_at)
                    VALUES (:userId, :productId, 1, CURRENT_TIMESTAMP)
                    ON CONFLICT (user_id, product_id)
                    DO UPDATE SET
                        view_count = user_product_views.view_count + 1,
                        last_viewed_at = CURRENT_TIMESTAMP
                    """, params);
            return;
        }

        int updated = jdbcTemplate.update("""
                UPDATE user_product_views
                SET view_count = view_count + 1,
                    last_viewed_at = CURRENT_TIMESTAMP
                WHERE user_id = :userId
                  AND product_id = :productId
                """, params);
        if (updated == 0) {
            jdbcTemplate.update("""
                    INSERT INTO user_product_views (user_id, product_id, view_count, last_viewed_at)
                    VALUES (:userId, :productId, 1, CURRENT_TIMESTAMP)
                    """, params);
        }
    }

    public int pruneOldViews(UUID userId, int keepLimit) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("keepLimit", keepLimit);
        return jdbcTemplate.update("""
                DELETE FROM user_product_views
                WHERE user_id = :userId
                  AND product_id NOT IN (
                      SELECT product_id FROM (
                          SELECT product_id
                          FROM user_product_views
                          WHERE user_id = :userId
                          ORDER BY last_viewed_at DESC, product_id DESC
                          LIMIT :keepLimit
                      ) keep_views
                  )
                """, params);
    }

    private boolean isPostgreSql() {
        Boolean cached = this.postgreSql;
        if (cached != null) {
            return cached;
        }
        try (Connection connection = dataSource.getConnection()) {
            String productName = connection.getMetaData().getDatabaseProductName();
            boolean detected = productName != null && productName.toLowerCase(Locale.ROOT).contains("postgresql");
            this.postgreSql = detected;
            return detected;
        } catch (SQLException ex) {
            return false;
        }
    }

    private static ProductMeta mapProductMeta(ResultSet rs) throws SQLException {
        Timestamp createdAt = rs.getTimestamp("created_at");
        BigDecimal rating = rs.getBigDecimal("rating");
        BigDecimal basePrice = rs.getBigDecimal("base_price");
        return new ProductMeta(
                rs.getInt("product_id"),
                rs.getObject("subcategory_id", UUID.class),
                rs.getString("subcategory_name"),
                rs.getObject("category_id", UUID.class),
                rs.getString("category_name"),
                rs.getObject("department_id", UUID.class),
                rs.getString("brand"),
                basePrice != null ? basePrice : BigDecimal.ZERO,
                rating != null ? rating : BigDecimal.ZERO,
                rs.getBoolean("is_featured"),
                createdAt != null ? createdAt.toInstant() : Instant.EPOCH
        );
    }

    private static final RowMapper<ProductMeta> PRODUCT_META_MAPPER = (rs, rowNum) -> mapProductMeta(rs);

    private static final RowMapper<CandidateProduct> CANDIDATE_MAPPER = (rs, rowNum) -> new CandidateProduct(
            mapProductMeta(rs),
            rs.getLong("co_purchase_count"),
            rs.getLong("sales_30d")
    );

    private static final RowMapper<UserSignalRow> USER_SIGNAL_MAPPER = (rs, rowNum) -> {
        Timestamp signalAt = rs.getTimestamp("signal_at");
        return new UserSignalRow(
                mapProductMeta(rs),
                signalAt != null ? signalAt.toInstant() : Instant.EPOCH
        );
    };

    private static final RowMapper<CartSignalRow> CART_SIGNAL_MAPPER = (rs, rowNum) -> {
        Timestamp signalAt = rs.getTimestamp("signal_at");
        BigDecimal unitPrice = rs.getBigDecimal("unit_price");
        return new CartSignalRow(
                mapProductMeta(rs),
                unitPrice != null ? unitPrice : BigDecimal.ZERO,
                rs.getInt("quantity"),
                rs.getBoolean("is_selected"),
                signalAt != null ? signalAt.toInstant() : Instant.EPOCH
        );
    };

    public record ProductMeta(
            Integer productId,
            UUID subcategoryId,
            String subcategoryName,
            UUID categoryId,
            String categoryName,
            UUID departmentId,
            String brand,
            BigDecimal basePrice,
            BigDecimal rating,
            boolean featured,
            Instant createdAt
    ) {
    }

    public record CandidateProduct(
            ProductMeta meta,
            long coPurchaseCount,
            long sales30d
    ) {
    }

    public record UserSignalRow(
            ProductMeta meta,
            Instant signalAt
    ) {
    }

    public record CartSignalRow(
            ProductMeta meta,
            BigDecimal unitPrice,
            int quantity,
            boolean selected,
            Instant signalAt
    ) {
    }
}
