package com.ma.backend.db;

import com.ma.backend.modules.address.entity.UserAddress;
import com.ma.backend.modules.cart.entity.CartItem;
import com.ma.backend.modules.catalog.entity.Category;
import com.ma.backend.modules.catalog.entity.Department;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductImage;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.catalog.entity.Subcategory;
import com.ma.backend.modules.cms.entity.HomeBanner;
import com.ma.backend.modules.cms.entity.StoreSettings;
import com.ma.backend.modules.inventory.entity.InventoryReservation;
import com.ma.backend.modules.order.entity.Order;
import com.ma.backend.modules.order.entity.OrderItem;
import com.ma.backend.modules.order.entity.OrderStatusHistory;
import com.ma.backend.modules.payment.entity.PaymentStatusHistory;
import com.ma.backend.modules.payment.entity.PaymentTransaction;
import com.ma.backend.modules.payment.entity.RefundRequest;
import com.ma.backend.modules.promotion.entity.Promotion;
import com.ma.backend.modules.promotion.entity.PromotionUsage;
import com.ma.backend.modules.recommendation.entity.RecommendationEvent;
import com.ma.backend.modules.recommendation.entity.UserProductView;
import com.ma.backend.modules.review.entity.ProductReview;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.wishlist.entity.WishlistItem;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.UniqueConstraint;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlywayMigrationVerificationTest {

    private static final Pattern FLYWAY_FILENAME = Pattern.compile("^V(\\d+(?:_\\d+)*)__[a-z0-9_]+\\.sql$");
    private static final Pattern CREATE_TABLE_PATTERN = Pattern.compile(
            "CREATE\\s+TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?([a-z_]+)\\s*\\(",
            Pattern.CASE_INSENSITIVE
    );

    private static final List<Class<?>> JPA_ENTITIES = List.of(
            User.class,
            UserAddress.class,
            CartItem.class,
            InventoryReservation.class,
            Order.class,
            OrderItem.class,
            OrderStatusHistory.class,
            PaymentTransaction.class,
            PaymentStatusHistory.class,
            RefundRequest.class,
            Promotion.class,
            PromotionUsage.class,
            WishlistItem.class,
            ProductReview.class,
            Department.class,
            Category.class,
            Subcategory.class,
            Product.class,
            ProductImage.class,
            ProductVariant.class,
            HomeBanner.class,
            StoreSettings.class,
            UserProductView.class,
            RecommendationEvent.class
    );

    @Test
    void migrationFilesFollowOrderedFlywayVersioning() throws IOException {
        Map<String, String> migrations = loadMigrations();

        assertTrue(migrations.containsKey("V1__initial_schema.sql"));
        assertTrue(migrations.containsKey("V1_1__database_audit_fixes.sql"));
        assertTrue(migrations.containsKey("V1_2__security_and_rls_guardrails.sql"));
        assertTrue(migrations.containsKey("V1_3__schema_constraints_and_indexes.sql"));
        assertTrue(migrations.containsKey("V1_4__inventory_reservations.sql"));
        assertTrue(migrations.containsKey("V1_5__order_idempotency_key.sql"));
        assertTrue(migrations.containsKey("V1_6__payment_transactions.sql"));
        assertTrue(migrations.containsKey("V1_7__retire_legacy_khqr_expiry_function.sql"));
        assertTrue(migrations.containsKey("V1_8__refund_requests_and_payment_refund_status.sql"));
        assertTrue(migrations.containsKey("V1_9__analytics_reporting_indexes.sql"));
        assertTrue(migrations.containsKey("V1_10__recommendations_and_events.sql"));
        assertTrue(migrations.containsKey("V1_11__payment_methods_and_cod.sql"));
        assertTrue(migrations.containsKey("V1_12__rename_shop_to_clothesdev.sql"));
        assertTrue(migrations.containsKey("V1_13__user_auth_providers.sql"));

        List<MigrationVersion> versions = new ArrayList<>();
        Set<MigrationVersion> seen = new HashSet<>();
        for (String filename : migrations.keySet()) {
            Matcher matcher = FLYWAY_FILENAME.matcher(filename);
            assertTrue(matcher.matches(), "Invalid Flyway migration filename: " + filename);
            MigrationVersion version = MigrationVersion.fromVersion(matcher.group(1).replace('_', '.'));
            assertTrue(seen.add(version), "Duplicate Flyway migration version: " + version);
            versions.add(version);
        }

        List<MigrationVersion> sorted = versions.stream().sorted().toList();
        assertEquals(sorted.size(), versions.size());
    }

    @Test
    void requiredExtensionsPostGisAndRowLevelSecurityAreDeclaredForAllTables() throws IOException {
        Map<String, String> migrations = loadMigrations();
        String v1 = migrations.get("V1__initial_schema.sql");
        String v11 = migrations.get("V1_1__database_audit_fixes.sql");
        String v12 = migrations.get("V1_2__security_and_rls_guardrails.sql");

        assertTrue(v1.contains("CREATE EXTENSION IF NOT EXISTS \"uuid-ossp\""));
        assertTrue(v1.contains("CREATE EXTENSION IF NOT EXISTS \"postgis\""));
        assertTrue(v1.contains("CREATE EXTENSION IF NOT EXISTS \"pg_trgm\""));
        assertTrue(v1.contains("GEOMETRY(Point, 4326)"));
        assertTrue(v1.contains("USING GIST("));

        Set<String> tables = new HashSet<>();
        collectCreatedTables(v1, tables);
        collectCreatedTables(v11, tables);
        assertEquals(24, tables.size(), "Expected 24 canonical public tables across V1 and V1_1");

        for (String table : tables) {
            assertTrue(
                    v12.contains("ALTER TABLE " + table + " ENABLE ROW LEVEL SECURITY"),
                    "Missing RLS enablement in V1_2 for table: " + table
            );
        }
    }

    @Test
    void v13MigrationAddsIdempotentConstraintsAndIndexes() throws IOException {
        String v13 = loadMigrations().get("V1_3__schema_constraints_and_indexes.sql");
        assertNotNull(v13);

        List<String> expectedObjects = List.of(
                "DROP CONSTRAINT IF EXISTS categories_slug_key",
                "uq_categories_department_slug",
                "uq_user_addresses_single_default",
                "uq_user_payment_methods_single_default",
                "chk_users_role_valid",
                "chk_variant_price_override_positive",
                "chk_orders_subtotal_non_negative",
                "idx_orders_pending_khqr_expiry",
                "idx_order_items_product",
                "idx_order_items_variant",
                "idx_cart_items_variant",
                "idx_api_keys_created_by"
        );
        for (String token : expectedObjects) {
            assertTrue(v13.contains(token), "V1_3 missing expected token: " + token);
        }
    }

    @Test
    void v14MigrationAddsInventoryReservationsTableRlsAndIndexes() throws IOException {
        String v14 = loadMigrations().get("V1_4__inventory_reservations.sql");
        assertNotNull(v14);

        List<String> expectedTokens = List.of(
                "CREATE TABLE IF NOT EXISTS inventory_reservations",
                "chk_inventory_res_qty_positive",
                "chk_inventory_res_status_valid",
                "uq_inventory_res_key_variant",
                "idx_inventory_res_key",
                "idx_inventory_res_order",
                "idx_inventory_res_variant_active",
                "idx_inventory_res_expiry",
                "idx_inventory_res_user",
                "ALTER TABLE inventory_reservations ENABLE ROW LEVEL SECURITY"
        );
        for (String token : expectedTokens) {
            assertTrue(v14.contains(token), "V1_4 missing expected token: " + token);
        }
    }

    @Test
    void v15MigrationAddsOrderIdempotencyKey() throws IOException {
        String v15 = loadMigrations().get("V1_5__order_idempotency_key.sql");
        assertNotNull(v15);
        assertTrue(v15.contains("idempotency_key"));
        assertTrue(v15.contains("uq_orders_customer_idempotency_key"));
    }

    @Test
    void v16MigrationAddsPaymentTablesRlsAndIndexes() throws IOException {
        String v16 = loadMigrations().get("V1_6__payment_transactions.sql");
        assertNotNull(v16);

        List<String> expectedTokens = List.of(
                "CREATE TABLE IF NOT EXISTS payment_transactions",
                "CREATE TABLE IF NOT EXISTS payment_status_history",
                "chk_payment_tx_amount_positive",
                "chk_payment_tx_status_valid",
                "chk_payment_tx_currency_valid",
                "uq_payment_tx_active_pending_order",
                "uq_payment_tx_provider_tx_id",
                "idx_payment_tx_pending_expiry",
                "ALTER TABLE payment_transactions ENABLE ROW LEVEL SECURITY",
                "ALTER TABLE payment_status_history ENABLE ROW LEVEL SECURITY"
        );
        for (String token : expectedTokens) {
            assertTrue(v16.contains(token), "V1_6 missing expected token: " + token);
        }
    }

    @Test
    void v17MigrationRetiresLegacyKhqrExpiryFunction() throws IOException {
        String v17 = loadMigrations().get("V1_7__retire_legacy_khqr_expiry_function.sql");
        assertNotNull(v17);
        assertTrue(v17.contains("DROP FUNCTION IF EXISTS fn_release_expired_khqr_orders()"));
    }

    @Test
    void v18MigrationAddsRefundLedgerAndPaymentRefundStatus() throws IOException {
        String v18 = loadMigrations().get("V1_8__refund_requests_and_payment_refund_status.sql");
        assertNotNull(v18);
        List<String> expectedTokens = List.of(
                "CREATE TABLE IF NOT EXISTS refund_requests",
                "'REFUNDED'",
                "chk_refund_req_amount_positive",
                "chk_refund_req_currency_valid",
                "chk_refund_req_status_valid",
                "uq_refund_req_active_order",
                "uq_refund_req_customer_idempotency",
                "uq_refund_req_payout_ref",
                "ALTER TABLE refund_requests ENABLE ROW LEVEL SECURITY"
        );
        for (String token : expectedTokens) {
            assertTrue(v18.contains(token), "V1_8 missing expected token: " + token);
        }
    }

    @Test
    void v19MigrationAddsAnalyticsReportingIndexes() throws IOException {
        String v19 = loadMigrations().get("V1_9__analytics_reporting_indexes.sql");
        assertNotNull(v19);
        assertTrue(v19.contains("idx_orders_status_created_at"));
        assertTrue(v19.contains("idx_refund_req_status_completed_at"));
    }

    @Test
    void v110MigrationAddsRecommendationTablesConstraintsIndexesAndRls() throws IOException {
        String v110 = loadMigrations().get("V1_10__recommendations_and_events.sql");
        assertNotNull(v110);
        List<String> expectedTokens = List.of(
                "CREATE TABLE IF NOT EXISTS user_product_views",
                "CREATE TABLE IF NOT EXISTS recommendation_events",
                "chk_user_product_views_count_positive",
                "chk_rec_events_surface",
                "chk_rec_events_type",
                "chk_rec_events_position_non_negative",
                "idx_user_product_views_user_recent",
                "idx_rec_events_surface_type_created",
                "idx_rec_events_product_created",
                "REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE user_product_views, recommendation_events FROM anon",
                "REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE user_product_views, recommendation_events FROM authenticated",
                "ALTER TABLE user_product_views ENABLE ROW LEVEL SECURITY",
                "ALTER TABLE recommendation_events ENABLE ROW LEVEL SECURITY"
        );
        for (String token : expectedTokens) {
            assertTrue(v110.contains(token), "V1_10 missing expected token: " + token);
        }
    }

    @Test
    void v111MigrationAddsPaymentMethodTogglesAndCodSupport() throws IOException {
        String v111 = loadMigrations().get("V1_11__payment_methods_and_cod.sql");
        assertNotNull(v111);
        List<String> expectedTokens = List.of(
                "bakong_khqr_enabled",
                "cash_on_delivery_enabled",
                "default_payment_method",
                "chk_store_settings_default_payment_method",
                "chk_store_settings_at_least_one_payment_method",
                "chk_orders_payment_method_valid",
                "ALTER COLUMN merchant_account_id DROP NOT NULL",
                "ALTER COLUMN khqr_payload DROP NOT NULL",
                "ALTER COLUMN khqr_md5 DROP NOT NULL",
                "ALTER COLUMN expires_at DROP NOT NULL",
                "chk_payment_tx_provider_valid",
                "chk_payment_tx_khqr_fields_required"
        );
        for (String token : expectedTokens) {
            assertTrue(v111.contains(token), "V1_11 missing expected token: " + token);
        }
    }

    @Test
    void v112MigrationRenamesOnlyTheOldDefaultStoreName() throws IOException {
        String v112 = loadMigrations().get("V1_12__rename_shop_to_clothesdev.sql");
        assertNotNull(v112);
        assertTrue(v112.contains("SET DEFAULT 'ClothesDev'"));
        assertTrue(v112.contains("WHERE store_name = 'MA Atelier'"));
    }

    @Test
    void v113MigrationAddsUserAuthProviderColumnsConstraintsAndIndex() throws IOException {
        String v113 = loadMigrations().get("V1_13__user_auth_providers.sql");
        assertNotNull(v113);
        List<String> expectedTokens = List.of(
                "auth_provider",
                "linked_providers",
                "chk_users_auth_provider_valid",
                "chk_users_linked_providers_non_blank",
                "idx_users_auth_provider"
        );
        for (String token : expectedTokens) {
            assertTrue(v113.contains(token), "V1_13 missing expected token: " + token);
        }
    }

    @Test
    void jpaEntitiesAlignWithMigrationTablesAndColumns() throws IOException, NoSuchFieldException {
        Map<String, String> migrations = loadMigrations();
        String combinedSql = String.join("\n", migrations.values()).toLowerCase(Locale.ROOT);

        Table categoryTable = Category.class.getAnnotation(Table.class);
        assertNotNull(categoryTable);
        List<String> constraintNames = Arrays.stream(categoryTable.uniqueConstraints())
                .map(UniqueConstraint::name)
                .toList();
        assertTrue(constraintNames.contains("uq_categories_department_slug"));
        assertEquals("TEXT", Category.class.getDeclaredField("imageUrl").getAnnotation(Column.class).columnDefinition());
        assertEquals("TEXT", Category.class.getDeclaredField("iconUrl").getAnnotation(Column.class).columnDefinition());
        assertFalse(Category.class.getDeclaredField("slug").getAnnotation(Column.class).unique());

        for (Class<?> entityClass : JPA_ENTITIES) {
            assertNotNull(entityClass.getAnnotation(Entity.class));
            Table tableAnnotation = entityClass.getAnnotation(Table.class);
            assertNotNull(tableAnnotation, "Missing @Table on " + entityClass.getSimpleName());
            String tableName = tableAnnotation.name().toLowerCase(Locale.ROOT);
            assertTrue(combinedSql.contains("create table if not exists " + tableName),
                    "Table not found in migrations: " + tableName);

            for (Field field : entityClass.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())
                        || field.isAnnotationPresent(Transient.class)
                        || field.isAnnotationPresent(OneToMany.class)) {
                    continue;
                }
                String columnName = resolveColumnName(field);
                assertTrue(
                        Pattern.compile("\\b" + Pattern.quote(columnName) + "\\b").matcher(combinedSql).find(),
                        "Column '" + columnName + "' on " + entityClass.getSimpleName() + " not found in migrations"
                );
            }
        }
    }

    private Map<String, String> loadMigrations() throws IOException {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource[] resources = resolver.getResources("classpath*:db/migration/*.sql");
        Map<String, String> result = new HashMap<>();
        for (Resource resource : resources) {
            String filename = resource.getFilename();
            if (filename != null) {
                result.put(filename, new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return result;
    }

    private void collectCreatedTables(String sql, Set<String> tables) {
        Matcher matcher = CREATE_TABLE_PATTERN.matcher(sql);
        while (matcher.find()) {
            tables.add(matcher.group(1).toLowerCase(Locale.ROOT));
        }
    }

    private String resolveColumnName(Field field) {
        Column col = field.getAnnotation(Column.class);
        if (col != null && !col.name().isBlank()) {
            return col.name().toLowerCase(Locale.ROOT);
        }
        JoinColumn joinCol = field.getAnnotation(JoinColumn.class);
        if (joinCol != null && !joinCol.name().isBlank()) {
            return joinCol.name().toLowerCase(Locale.ROOT);
        }
        return camelToSnake(field.getName());
    }

    private String camelToSnake(String name) {
        return name.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }
}
