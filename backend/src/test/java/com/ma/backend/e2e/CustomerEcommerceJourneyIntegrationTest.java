package com.ma.backend.e2e;

import com.ma.backend.common.exception.ApiException;
import com.ma.backend.config.RequestIdFilter;
import com.ma.backend.common.exception.PaymentProviderException;
import com.ma.backend.modules.payment.client.BakongApiClient;
import com.ma.backend.modules.payment.client.BakongTransactionCheckResult;
import com.ma.backend.modules.payment.service.PaymentExpiryService;
import com.ma.backend.modules.user.client.SupabaseAuthAdminClient;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"app.security.mode=supabase-jwt"})
@ActiveProfiles("test")
class CustomerEcommerceJourneyIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private RequestIdFilter requestIdFilter;

    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PaymentExpiryService paymentExpiryService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private BakongApiClient bakongApiClient;

    @MockitoBean
    private SupabaseAuthAdminClient supabaseAuthAdminClient;

    private MockMvc mockMvc;

    private UUID departmentId;
    private UUID categoryId;
    private UUID subcategoryId;
    private Integer productAId;
    private UUID activeVariantAId;
    private UUID inactiveVariantAId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .addFilters(requestIdFilter, springSecurityFilterChain)
                .build();

        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(
                new ClassPathResource("sql/ecommerce-e2e-schema.sql")
        );
        populator.execute(dataSource);

        departmentId = UUID.randomUUID();
        categoryId = UUID.randomUUID();
        subcategoryId = UUID.randomUUID();
        productAId = 101;
        activeVariantAId = UUID.randomUUID();
        inactiveVariantAId = UUID.randomUUID();
        UUID productBVariantId = UUID.randomUUID();

        jdbcTemplate.update(
                "INSERT INTO departments (id, slug, name, display_order) VALUES (?, 'women', 'Women', 1)",
                departmentId
        );
        jdbcTemplate.update(
                "INSERT INTO categories (id, department_id, slug, name, display_order) VALUES (?, ?, 'outerwear', 'Outerwear', 1)",
                categoryId, departmentId
        );
        jdbcTemplate.update(
                "INSERT INTO subcategories (id, category_id, slug, name) VALUES (?, ?, 'coats', 'Coats')",
                subcategoryId, categoryId
        );

        jdbcTemplate.update(
                """
                INSERT INTO products (id, uuid_id, subcategory_id, title, brand, description, base_price, original_price,
                    discount_percent, is_new, is_featured, is_active)
                VALUES (?, ?, ?, 'Classic Wool Coat', 'MA Atelier', 'Tailored everyday coat', 60.00, 60.00, 0, FALSE, FALSE, TRUE)
                """,
                productAId, UUID.randomUUID(), subcategoryId
        );
        jdbcTemplate.update(
                "INSERT INTO product_images (id, product_id, image_url, display_order) VALUES (?, ?, 'https://cdn.ma.test/coat.jpg', 1)",
                UUID.randomUUID(), productAId
        );
        jdbcTemplate.update(
                """
                INSERT INTO product_variants (id, product_id, sku, color_name, color_hex, size, stock_quantity, is_active)
                VALUES (?, ?, 'MA-COAT-M', 'Charcoal', '#333333', 'M', 5, TRUE)
                """,
                activeVariantAId, productAId
        );
        jdbcTemplate.update(
                """
                INSERT INTO product_variants (id, product_id, sku, color_name, color_hex, size, stock_quantity, is_active)
                VALUES (?, ?, 'MA-COAT-XL', 'Charcoal', '#333333', 'XL', 10, FALSE)
                """,
                inactiveVariantAId, productAId
        );

        jdbcTemplate.update(
                """
                INSERT INTO products (id, uuid_id, subcategory_id, title, brand, description, base_price, original_price,
                    discount_percent, is_new, is_featured, is_active)
                VALUES (102, ?, ?, 'Signature Silk Blazer', 'MA Atelier', 'Featured silk blazer', 120.00, 120.00, 0, TRUE, TRUE, TRUE)
                """,
                UUID.randomUUID(), subcategoryId
        );
        jdbcTemplate.update(
                """
                INSERT INTO product_variants (id, product_id, sku, color_name, color_hex, size, stock_quantity, is_active)
                VALUES (?, 102, 'MA-BLAZER-L', 'Ivory', '#FFFFF0', 'L', 3, TRUE)
                """,
                productBVariantId
        );
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.execute("DROP TABLE IF EXISTS recommendation_events");
        jdbcTemplate.execute("DROP TABLE IF EXISTS user_product_views");
        jdbcTemplate.execute("DROP TABLE IF EXISTS store_settings");
        jdbcTemplate.execute("DROP TABLE IF EXISTS home_banners");
        jdbcTemplate.execute("DROP TABLE IF EXISTS refund_requests");
        jdbcTemplate.execute("DROP TABLE IF EXISTS payment_status_history");
        jdbcTemplate.execute("DROP TABLE IF EXISTS payment_transactions");
        jdbcTemplate.execute("DROP TABLE IF EXISTS promotion_usages");
        jdbcTemplate.execute("DROP TABLE IF EXISTS promotions");
        jdbcTemplate.execute("DROP TABLE IF EXISTS inventory_reservations");
        jdbcTemplate.execute("DROP TABLE IF EXISTS order_status_history");
        jdbcTemplate.execute("DROP TABLE IF EXISTS order_items");
        jdbcTemplate.execute("DROP TABLE IF EXISTS orders");
        jdbcTemplate.execute("DROP TABLE IF EXISTS product_reviews");
        jdbcTemplate.execute("DROP TABLE IF EXISTS user_wishlist");
        jdbcTemplate.execute("DROP TABLE IF EXISTS user_cart_items");
        jdbcTemplate.execute("DROP TABLE IF EXISTS user_addresses");
        jdbcTemplate.execute("DROP TABLE IF EXISTS product_images");
        jdbcTemplate.execute("DROP TABLE IF EXISTS product_variants");
        jdbcTemplate.execute("DROP TABLE IF EXISTS products");
        jdbcTemplate.execute("DROP TABLE IF EXISTS subcategories");
        jdbcTemplate.execute("DROP TABLE IF EXISTS categories");
        jdbcTemplate.execute("DROP TABLE IF EXISTS departments");
        jdbcTemplate.execute("DROP TABLE IF EXISTS users");
    }

    @Test
    void fullCustomerJourneyFromJwtLoginThroughCatalogCartCheckoutAndBakongPayment() throws Exception {
        // 1. CORS preflight for checkout (Idempotency-Key) and default-address (PATCH)
        mockMvc.perform(options("/api/v1/checkout/place-order")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "Authorization, Content-Type, Idempotency-Key"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));

        mockMvc.perform(options("/api/v1/address/" + UUID.randomUUID() + "/default")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "PATCH"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));

        mockMvc.perform(options("/api/v1/checkout/place-order")
                        .header("Origin", "https://evil.example.com")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());

        // 2. Unauthenticated protected route fails with 401 and emits correlation & security headers; probes remain public
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(RequestIdFilter.REQUEST_ID_HEADER))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"));

        // 3. Browse public taxonomy and full catalog (no isNew default hiding non-new items)
        mockMvc.perform(get("/api/v1/catalog/departments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload[0].id").value(departmentId.toString()));

        mockMvc.perform(get("/api/v1/catalog/departments/{deptId}/categories", departmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload[0].id").value(categoryId.toString()));

        mockMvc.perform(get("/api/v1/catalog/categories/{catId}/subcategories", categoryId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload[0].id").value(subcategoryId.toString()));

        mockMvc.perform(get("/api/v1/catalog/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/api/v1/catalog/products").param("sizes", "XL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/v1/catalog/products/homepage").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.exclusiveProducts.length()").value(2));

        // 4. Select product detail and extract active variant ID (inactive XL variant excluded)
        MvcResult detailResult = mockMvc.perform(get("/api/v1/catalog/products/{id}", productAId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.variants.length()").value(1))
                .andExpect(jsonPath("$.payload.variants[0].id").value(activeVariantAId.toString()))
                .andReturn();
        String selectedVariantId = readPayload(detailResult).path("variants").get(0).path("id").asString();

        // 5. Customer login via Supabase Bearer JWT auto-provisions public.users row
        UUID customerId = UUID.randomUUID();
        String jwtToken = "supabase-e2e-token-1";
        stubSupabaseJwt(jwtToken, customerId, "dara.sok@example.com", "Sok Dara");

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + jwtToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.id").value(customerId.toString()))
                .andExpect(jsonPath("$.payload.role").value("ROLE_CUSTOMER"))
                .andExpect(jsonPath("$.payload.fullName").value("Sok Dara"));

        // 6. Create shipping address
        MvcResult addressResult = mockMvc.perform(post("/api/v1/address")
                        .header("Authorization", "Bearer " + jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "label": "Home",
                                  "recipientName": "Sok Dara",
                                  "phone": "+85512345678",
                                  "street": "No. 12, Street 271",
                                  "city": "Phnom Penh",
                                  "country": "Cambodia"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.default").value(true))
                .andReturn();
        String shippingAddressId = readPayload(addressResult).path("id").asString();

        // 7. Add variant to cart and inspect cart
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "variantId": "%s",
                                  "quantity": 2
                                }
                                """.formatted(selectedVariantId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.totalQuantity").value(2))
                .andExpect(jsonPath("$.payload.estimatedSubtotal").value(120.00));

        // 8. Checkout preview & idempotent place-order
        mockMvc.perform(post("/api/v1/checkout/preview")
                        .header("Authorization", "Bearer " + jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "shippingAddressId": "%s"
                                }
                                """.formatted(shippingAddressId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.subtotal").value(120.00))
                .andExpect(jsonPath("$.payload.shippingFee").value(0.00))
                .andExpect(jsonPath("$.payload.totalAmount").value(120.00))
                .andExpect(jsonPath("$.payload.estimatedShipDate").isNotEmpty())
                .andExpect(jsonPath("$.payload.refundWindowDays").value(7));

        String placeOrderBody = """
                {
                  "shippingAddressId": "%s",
                  "notes": "Call upon arrival"
                }
                """.formatted(shippingAddressId);
        MvcResult orderResult = mockMvc.perform(post("/api/v1/checkout/place-order")
                        .header("Authorization", "Bearer " + jwtToken)
                        .header("Idempotency-Key", "idem-e2e-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(placeOrderBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.status").value("PAYMENT_PENDING"))
                .andExpect(jsonPath("$.payload.estimatedShipDate").isNotEmpty())
                .andExpect(jsonPath("$.payload.refundWindowDays").value(7))
                .andReturn();
        JsonNode orderPayload = readPayload(orderResult);
        String orderId = orderPayload.path("orderId").asString();
        String orderNumber = orderPayload.path("orderNumber").asString();

        // Idempotent retry returns same orderId without double-reserving stock
        mockMvc.perform(post("/api/v1/checkout/place-order")
                        .header("Authorization", "Bearer " + jwtToken)
                        .header("Idempotency-Key", "idem-e2e-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(placeOrderBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.orderId").value(orderId));

        mockMvc.perform(get("/api/v1/cart")
                        .header("Authorization", "Bearer " + jwtToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.totalQuantity").value(0));
        assertEquals(3, currentVariantStock(activeVariantAId));

        // 9. Initiate Bakong KHQR payment, check status, verify payment, and track paid order
        MvcResult khqrResult = mockMvc.perform(post("/api/v1/payments/khqr/initiate")
                        .header("Authorization", "Bearer " + jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderId": "%s"
                                }
                                """.formatted(orderId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.paymentStatus").value("PENDING"))
                .andReturn();
        JsonNode khqrPayload = readPayload(khqrResult);
        String md5 = khqrPayload.path("md5").asString();
        assertFalse(khqrPayload.path("qrPayload").asString().isBlank());
        assertEquals(32, md5.length());

        mockMvc.perform(get("/api/v1/payments/khqr/status/{orderId}", orderId)
                        .header("Authorization", "Bearer " + jwtToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.paymentStatus").value("PENDING"))
                .andExpect(jsonPath("$.payload.orderStatus").value("PAYMENT_PENDING"));

        when(bakongApiClient.checkTransactionByMd5(md5)).thenReturn(new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.PAID,
                0,
                "Success",
                "bk-e2e-tx-001",
                "dara@aclb",
                "ma_atelier@bkrt",
                "USD",
                new BigDecimal("120.00"),
                orderNumber,
                1718000000000L,
                1718000001000L
        ));

        mockMvc.perform(post("/api/v1/payments/khqr/verify/{orderId}", orderId)
                        .header("Authorization", "Bearer " + jwtToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.payload.orderStatus").value("PAID"))
                .andExpect(jsonPath("$.payload.providerTransactionId").value("bk-e2e-tx-001"));

        mockMvc.perform(get("/api/v1/orders/{orderId}", orderId)
                        .header("Authorization", "Bearer " + jwtToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("PAID"))
                .andExpect(jsonPath("$.payload.paymentTransactionId").value("bk-e2e-tx-001"))
                .andExpect(jsonPath("$.payload.estimatedShipDate").isNotEmpty())
                .andExpect(jsonPath("$.payload.refundWindowDays").value(7))
                .andExpect(jsonPath("$.payload.refundEligibleUntil").isNotEmpty())
                .andExpect(jsonPath("$.payload.statusHistory.length()").value(2));

        assertEquals(3, currentVariantStock(activeVariantAId));
        assertEquals(
                "CONSUMED",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM inventory_reservations WHERE order_id = ?",
                        String.class,
                        UUID.fromString(orderId)
                )
        );
    }

    @Test
    void cancellingPendingOrderAfterKhqrInitiateSynchronizesPaymentAndRestoresStock() throws Exception {
        UUID customerId = UUID.randomUUID();
        String jwtToken = "supabase-e2e-token-cancel";
        stubSupabaseJwt(jwtToken, customerId, "cancel.buyer@example.com", "Cancel Buyer");

        String shippingAddressId = createDefaultAddress(jwtToken);
        addToCart(jwtToken, activeVariantAId, 2);
        String orderId = placeOrder(jwtToken, shippingAddressId, "idem-cancel-001").path("orderId").asString();
        assertEquals(3, currentVariantStock(activeVariantAId));

        mockMvc.perform(post("/api/v1/payments/khqr/initiate")
                        .header("Authorization", "Bearer " + jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\": \"" + orderId + "\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/orders/{orderId}/cancel", orderId)
                        .header("Authorization", "Bearer " + jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\": \"Changed size\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("CANCELLED"))
                .andExpect(jsonPath("$.payload.estimatedShipDate").doesNotExist())
                .andExpect(jsonPath("$.payload.refundEligibleUntil").doesNotExist());

        mockMvc.perform(get("/api/v1/payments/khqr/status/{orderId}", orderId)
                        .header("Authorization", "Bearer " + jwtToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.orderStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.payload.paymentStatus").value("FAILED"));

        UUID orderUuid = UUID.fromString(orderId);
        assertEquals(5, currentVariantStock(activeVariantAId));
        assertEquals("RELEASED", jdbcTemplate.queryForObject(
                "SELECT status FROM inventory_reservations WHERE order_id = ?", String.class, orderUuid));
        assertEquals("FAILED", jdbcTemplate.queryForObject(
                "SELECT status FROM payment_transactions WHERE order_id = ?", String.class, orderUuid));
        assertEquals(1, jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM payment_status_history psh
                JOIN payment_transactions pt ON pt.id = psh.payment_id
                WHERE pt.order_id = ? AND psh.from_status = 'PENDING' AND psh.to_status = 'FAILED'
                  AND psh.source = 'CUSTOMER_CANCEL'
                """,
                Integer.class,
                orderUuid
        ));
    }

    @Test
    void bakongVerificationMismatchPersistsFailedPaymentAuditDespiteConflictResponse() throws Exception {
        UUID customerId = UUID.randomUUID();
        String jwtToken = "supabase-e2e-token-mismatch";
        stubSupabaseJwt(jwtToken, customerId, "mismatch.buyer@example.com", "Mismatch Buyer");

        String shippingAddressId = createDefaultAddress(jwtToken);
        addToCart(jwtToken, activeVariantAId, 1);
        JsonNode orderPayload = placeOrder(jwtToken, shippingAddressId, "idem-mismatch-001");
        String orderId = orderPayload.path("orderId").asString();
        String orderNumber = orderPayload.path("orderNumber").asString();

        MvcResult khqrResult = mockMvc.perform(post("/api/v1/payments/khqr/initiate")
                        .header("Authorization", "Bearer " + jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\": \"" + orderId + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String md5 = readPayload(khqrResult).path("md5").asString();

        when(bakongApiClient.checkTransactionByMd5(md5)).thenReturn(new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.PAID,
                0,
                "Success",
                "bk-tampered-tx",
                "attacker@aclb",
                "ma_atelier@bkrt",
                "USD",
                new BigDecimal("1.00"),
                orderNumber,
                1718000000000L,
                1718000001000L
        ));

        mockMvc.perform(post("/api/v1/payments/khqr/verify/{orderId}", orderId)
                        .header("Authorization", "Bearer " + jwtToken))
                .andExpect(status().isConflict());

        UUID orderUuid = UUID.fromString(orderId);
        assertEquals("PAYMENT_PENDING", jdbcTemplate.queryForObject(
                "SELECT status FROM orders WHERE id = ?", String.class, orderUuid));
        Map<String, Object> paymentRow = jdbcTemplate.queryForMap(
                "SELECT status, failure_reason, redacted_provider_metadata FROM payment_transactions WHERE order_id = ?",
                orderUuid
        );
        assertEquals("FAILED", paymentRow.get("status"));
        assertTrue(String.valueOf(paymentRow.get("failure_reason")).contains("Payment amount mismatch"));
        assertNotNull(paymentRow.get("redacted_provider_metadata"));
        assertEquals(1, jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM payment_status_history psh
                JOIN payment_transactions pt ON pt.id = psh.payment_id
                WHERE pt.order_id = ? AND psh.to_status = 'FAILED'
                """,
                Integer.class,
                orderUuid
        ));
    }

    @Test
    void fullCustomerJourneyPaidOrderToCustomerRefundRequestAdminApprovalCompletionAndRestock() throws Exception {
        UUID customerId = UUID.randomUUID();
        String customerToken = "supabase-e2e-refund-customer";
        stubSupabaseJwt(customerToken, customerId, "refund.buyer@example.com", "Refund Buyer");

        UUID adminId = UUID.randomUUID();
        String adminToken = "supabase-e2e-refund-admin";
        stubSupabaseJwt(adminToken, adminId, "admin.refund@example.com", "Admin User");
        jdbcTemplate.update(
                "INSERT INTO users (id, email, full_name, tier, role, is_active) VALUES (?, 'admin.refund@example.com', 'Admin User', 'Member', 'ROLE_ADMIN', TRUE)",
                adminId
        );

        String shippingAddressId = createDefaultAddress(customerToken);
        addToCart(customerToken, activeVariantAId, 2);
        JsonNode orderPayload = placeOrder(customerToken, shippingAddressId, "idem-refund-order-1");
        String orderId = orderPayload.path("orderId").asString();
        String orderNumber = orderPayload.path("orderNumber").asString();
        assertEquals(3, currentVariantStock(activeVariantAId));

        MvcResult khqrResult = mockMvc.perform(post("/api/v1/payments/khqr/initiate")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\": \"" + orderId + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String md5 = readPayload(khqrResult).path("md5").asString();

        when(bakongApiClient.checkTransactionByMd5(md5)).thenReturn(new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.PAID,
                0,
                "Success",
                "bk-e2e-refund-tx-1",
                "dara@aclb",
                "ma_atelier@bkrt",
                "USD",
                new BigDecimal("120.00"),
                orderNumber,
                1718000000000L,
                1718000001000L
        ));

        mockMvc.perform(post("/api/v1/payments/khqr/verify/{orderId}", orderId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.orderStatus").value("PAID"));

        // Customer submits refund request (idempotent)
        String refundReqBody = "{\"reason\":\"Wrong coat size\",\"customerRefundAccount\":\"dara@aclb\"}";
        MvcResult refundCreateResult = mockMvc.perform(post("/api/v1/orders/{orderId}/refund-request", orderId)
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "idem-ref-req-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refundReqBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.status").value("REQUESTED"))
                .andExpect(jsonPath("$.payload.amount").value(120.00))
                .andReturn();
        String refundId = readPayload(refundCreateResult).path("refundId").asString();

        // Retry with same Idempotency-Key returns same refundId
        mockMvc.perform(post("/api/v1/orders/{orderId}/refund-request", orderId)
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "idem-ref-req-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refundReqBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.refundId").value(refundId));

        // Customer cannot call admin approve (403)
        mockMvc.perform(post("/api/v1/admin/refunds/{refundId}/approve", refundId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        // Admin approves refund
        mockMvc.perform(post("/api/v1/admin/refunds/{refundId}/approve", refundId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"Approved for return\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("APPROVED"));

        // Admin completes refund with payout reference & restock
        String completeBody = "{\"payoutReference\":\"BK-PAYOUT-E2E-1\",\"restockInventory\":true,\"note\":\"Transferred via Bakong\"}";
        mockMvc.perform(post("/api/v1/admin/refunds/{refundId}/complete", refundId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completeBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("COMPLETED"))
                .andExpect(jsonPath("$.payload.orderStatus").value("REFUNDED"))
                .andExpect(jsonPath("$.payload.paymentStatus").value("REFUNDED"))
                .andExpect(jsonPath("$.payload.restockInventory").value(true));

        // Idempotent repeat complete does not double-restock
        mockMvc.perform(post("/api/v1/admin/refunds/{refundId}/complete", refundId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completeBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("COMPLETED"));

        assertEquals(5, currentVariantStock(activeVariantAId));

        mockMvc.perform(get("/api/v1/orders/{orderId}/refund-request", orderId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("COMPLETED"))
                .andExpect(jsonPath("$.payload.payoutReference").value("BK-PAYOUT-E2E-1"));

        mockMvc.perform(get("/api/v1/orders/{orderId}", orderId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("REFUNDED"))
                .andExpect(jsonPath("$.payload.estimatedShipDate").doesNotExist())
                .andExpect(jsonPath("$.payload.refundEligibleUntil").doesNotExist());

        mockMvc.perform(get("/api/v1/payments/khqr/status/{orderId}", orderId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.orderStatus").value("REFUNDED"))
                .andExpect(jsonPath("$.payload.paymentStatus").value("REFUNDED"));

        // Admin visibility APIs reflect user, payment REFUNDED state, and dashboard summary KPIs
        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/api/v1/admin/payments")
                        .param("status", "REFUNDED")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/api/v1/admin/dashboard/summary")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.totalOrders").value(1))
                .andExpect(jsonPath("$.payload.refundedOrders").value(1))
                .andExpect(jsonPath("$.payload.completedRefundAmount").value(120.00))
                .andExpect(jsonPath("$.payload.lowStockVariantCount").value(2));
    }

    @Test
    void customerRefundRejectionAllowsSubsequentRetryAndProtectsNonPaidOrders() throws Exception {
        UUID customerId = UUID.randomUUID();
        String customerToken = "supabase-e2e-reject-customer";
        stubSupabaseJwt(customerToken, customerId, "reject.buyer@example.com", "Reject Buyer");

        UUID adminId = UUID.randomUUID();
        String adminToken = "supabase-e2e-reject-admin";
        stubSupabaseJwt(adminToken, adminId, "admin.reject@example.com", "Admin Reject");
        jdbcTemplate.update(
                "INSERT INTO users (id, email, full_name, tier, role, is_active) VALUES (?, 'admin.reject@example.com', 'Admin Reject', 'Member', 'ROLE_ADMIN', TRUE)",
                adminId
        );

        String shippingAddressId = createDefaultAddress(customerToken);
        addToCart(customerToken, activeVariantAId, 1);
        JsonNode orderPayload = placeOrder(customerToken, shippingAddressId, "idem-reject-order-1");
        String orderId = orderPayload.path("orderId").asString();
        String orderNumber = orderPayload.path("orderNumber").asString();

        // PAYMENT_PENDING order cannot request refund
        mockMvc.perform(post("/api/v1/orders/{orderId}/refund-request", orderId)
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "idem-unpaid-ref")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Not paid yet\"}"))
                .andExpect(status().isConflict());

        // Pay the order
        MvcResult khqrResult = mockMvc.perform(post("/api/v1/payments/khqr/initiate")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\": \"" + orderId + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String md5 = readPayload(khqrResult).path("md5").asString();

        when(bakongApiClient.checkTransactionByMd5(md5)).thenReturn(new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.PAID,
                0,
                "Success",
                "bk-e2e-reject-tx-1",
                "dara@aclb",
                "ma_atelier@bkrt",
                "USD",
                new BigDecimal("62.50"),
                orderNumber,
                1718000000000L,
                1718000001000L
        ));
        mockMvc.perform(post("/api/v1/payments/khqr/verify/{orderId}", orderId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk());

        // Submit and reject
        MvcResult firstRef = mockMvc.perform(post("/api/v1/orders/{orderId}/refund-request", orderId)
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "idem-ref-first")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"First reason\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String firstRefundId = readPayload(firstRef).path("refundId").asString();

        mockMvc.perform(post("/api/v1/admin/refunds/{refundId}/reject", firstRefundId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"Need receipt photo\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("REJECTED"));

        // Customer can submit a fresh refund request after rejection
        mockMvc.perform(post("/api/v1/orders/{orderId}/refund-request", orderId)
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "idem-ref-second")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Attached photo proof\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.status").value("REQUESTED"));

        mockMvc.perform(get("/api/v1/refunds")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void dualPaymentRuntimeToggleCodCheckoutDeliveryAnalyticsAndBakongReenableJourney() throws Exception {
        UUID customerId = UUID.randomUUID();
        String customerToken = "supabase-e2e-cod-customer";
        stubSupabaseJwt(customerToken, customerId, "cod.buyer@example.com", "Cod Buyer");

        UUID adminId = UUID.randomUUID();
        String adminToken = "supabase-e2e-cod-admin";
        stubSupabaseJwt(adminToken, adminId, "admin.cod@example.com", "Admin Cod");
        jdbcTemplate.update(
                "INSERT INTO users (id, email, full_name, tier, role, is_active) VALUES (?, 'admin.cod@example.com', 'Admin Cod', 'Member', 'ROLE_ADMIN', TRUE)",
                adminId
        );

        // Initially both payment methods are enabled and BAKONG_KHQR is the default
        mockMvc.perform(get("/api/v1/storefront/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.defaultPaymentMethod").value("BAKONG_KHQR"))
                .andExpect(jsonPath("$.payload.availablePaymentMethods.length()").value(2))
                .andExpect(jsonPath("$.payload.availablePaymentMethods[0].code").value("BAKONG_KHQR"))
                .andExpect(jsonPath("$.payload.availablePaymentMethods[0].enabled").value(true))
                .andExpect(jsonPath("$.payload.availablePaymentMethods[1].code").value("CASH_ON_DELIVERY"))
                .andExpect(jsonPath("$.payload.availablePaymentMethods[1].enabled").value(true));

        // Admin disables Bakong KHQR at runtime and sets Cash on Delivery as default
        mockMvc.perform(patch("/api/v1/admin/settings/payment-methods")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bakongKhqrEnabled": false,
                                  "cashOnDeliveryEnabled": true,
                                  "defaultPaymentMethod": "CASH_ON_DELIVERY"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.bakongKhqrEnabled").value(false))
                .andExpect(jsonPath("$.payload.cashOnDeliveryEnabled").value(true))
                .andExpect(jsonPath("$.payload.defaultPaymentMethod").value("CASH_ON_DELIVERY"));

        mockMvc.perform(get("/api/v1/storefront/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.defaultPaymentMethod").value("CASH_ON_DELIVERY"))
                .andExpect(jsonPath("$.payload.availablePaymentMethods.length()").value(2))
                .andExpect(jsonPath("$.payload.availablePaymentMethods[0].code").value("BAKONG_KHQR"))
                .andExpect(jsonPath("$.payload.availablePaymentMethods[0].enabled").value(false))
                .andExpect(jsonPath("$.payload.availablePaymentMethods[0].unavailableReason").isNotEmpty())
                .andExpect(jsonPath("$.payload.availablePaymentMethods[1].code").value("CASH_ON_DELIVERY"))
                .andExpect(jsonPath("$.payload.availablePaymentMethods[1].enabled").value(true))
                .andExpect(jsonPath("$.payload.availablePaymentMethods[1].isDefault").value(true));

        String shippingAddressId = createDefaultAddress(customerToken);
        addToCart(customerToken, activeVariantAId, 2);

        // Disabled BAKONG_KHQR is rejected at preview and place-order without consuming stock
        mockMvc.perform(post("/api/v1/checkout/preview")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "shippingAddressId": "%s",
                                  "paymentMethod": "BAKONG_KHQR"
                                }
                                """.formatted(shippingAddressId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("PAYMENT_METHOD_UNAVAILABLE"));

        mockMvc.perform(post("/api/v1/checkout/place-order")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "idem-bakong-disabled")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "shippingAddressId": "%s",
                                  "paymentMethod": "BAKONG_KHQR"
                                }
                                """.formatted(shippingAddressId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("PAYMENT_METHOD_UNAVAILABLE"));
        assertEquals(5, currentVariantStock(activeVariantAId));

        // Omitting paymentMethod in preview defaults to CASH_ON_DELIVERY
        mockMvc.perform(post("/api/v1/checkout/preview")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "shippingAddressId": "%s"
                                }
                                """.formatted(shippingAddressId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.paymentMethod").value("CASH_ON_DELIVERY"))
                .andExpect(jsonPath("$.payload.availablePaymentMethods.length()").value(2))
                .andExpect(jsonPath("$.payload.totalAmount").value(120.00));

        // Place COD order -> enters PROCESSING immediately with consumed stock and PENDING COD payment
        MvcResult codOrderResult = mockMvc.perform(post("/api/v1/checkout/place-order")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "idem-cod-e2e-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "shippingAddressId": "%s",
                                  "paymentMethod": "CASH_ON_DELIVERY"
                                }
                                """.formatted(shippingAddressId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.status").value("PROCESSING"))
                .andExpect(jsonPath("$.payload.paymentMethod").value("CASH_ON_DELIVERY"))
                .andExpect(jsonPath("$.payload.paymentExpiresAt").doesNotExist())
                .andReturn();
        JsonNode codOrderPayload = readPayload(codOrderResult);
        String orderId = codOrderPayload.path("orderId").asString();
        String orderNumber = codOrderPayload.path("orderNumber").asString();
        UUID orderUuid = UUID.fromString(orderId);

        assertEquals(3, currentVariantStock(activeVariantAId));
        assertEquals("CONSUMED", jdbcTemplate.queryForObject(
                "SELECT status FROM inventory_reservations WHERE order_id = ?", String.class, orderUuid));
        Map<String, Object> paymentRow = jdbcTemplate.queryForMap(
                "SELECT provider, status, khqr_payload, khqr_md5, expires_at FROM payment_transactions WHERE order_id = ?",
                orderUuid
        );
        assertEquals("CASH_ON_DELIVERY", paymentRow.get("provider"));
        assertEquals("PENDING", paymentRow.get("status"));
        assertNull(paymentRow.get("khqr_payload"));
        assertNull(paymentRow.get("khqr_md5"));
        assertNull(paymentRow.get("expires_at"));
        assertEquals(1, jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM payment_status_history psh
                JOIN payment_transactions pt ON pt.id = psh.payment_id
                WHERE pt.order_id = ? AND psh.to_status = 'PENDING' AND psh.source = 'COD_ORDER_PLACED'
                """,
                Integer.class,
                orderUuid
        ));

        // KHQR endpoints, refunds, and reviews are guarded while COD order is uncollected
        mockMvc.perform(post("/api/v1/payments/khqr/initiate")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"" + orderId + "\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/payments/khqr/status/{orderId}", orderId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/payments/khqr/verify/{orderId}", orderId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/admin/payments/{orderId}/reconcile", orderId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/orders/{orderId}/refund-request", orderId)
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "idem-cod-early-ref")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Not delivered yet\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/refund", orderId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/products/101/reviews")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5.0,\"title\":\"Nice\",\"comment\":\"Good\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/orders/{orderId}", orderId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.refundEligibleUntil").doesNotExist());

        // Dashboard excludes uncollected COD from recognized paid revenue/sales/top-products
        mockMvc.perform(get("/api/v1/admin/dashboard/summary")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.totalOrders").value(1))
                .andExpect(jsonPath("$.payload.grossPaidRevenue").value(0.00));
        mockMvc.perform(get("/api/v1/admin/dashboard/analytics")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.totalOrders").value(1))
                .andExpect(jsonPath("$.payload.paidOrders").value(0))
                .andExpect(jsonPath("$.payload.grossSales").value(0.00))
                .andExpect(jsonPath("$.payload.orderStatusCounts.PROCESSING").value(1));
        mockMvc.perform(get("/api/v1/admin/dashboard/top-products")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.length()").value(0));

        // Transition to READY_FOR_PICKUP -> customer can no longer self-cancel
        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/ready-for-pickup", orderId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("READY_FOR_PICKUP"));
        mockMvc.perform(post("/api/v1/orders/{orderId}/cancel", orderId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isConflict());

        // Dispatch -> Out for Delivery -> Deliver (auto-settles COD payment to PAID)
        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/dispatch", orderId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("DISPATCHED"));
        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/out-for-delivery", orderId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("OUT_FOR_DELIVERY"));
        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/deliver", orderId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("DELIVERED"))
                .andExpect(jsonPath("$.payload.deliveredAt").isNotEmpty())
                .andExpect(jsonPath("$.payload.paymentTransactionId").value("COD-" + orderNumber))
                .andExpect(jsonPath("$.payload.refundEligibleUntil").isNotEmpty());

        Map<String, Object> settledPayment = jdbcTemplate.queryForMap(
                "SELECT status, provider_transaction_id, verified_at FROM payment_transactions WHERE order_id = ?",
                orderUuid
        );
        assertEquals("PAID", settledPayment.get("status"));
        assertEquals("COD-" + orderNumber, settledPayment.get("provider_transaction_id"));
        assertNotNull(settledPayment.get("verified_at"));
        assertEquals(1, jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM payment_status_history psh
                JOIN payment_transactions pt ON pt.id = psh.payment_id
                WHERE pt.order_id = ? AND psh.from_status = 'PENDING' AND psh.to_status = 'PAID'
                  AND psh.source = 'COD_DELIVERED'
                """,
                Integer.class,
                orderUuid
        ));

        // Dashboard now recognizes the delivered COD order
        mockMvc.perform(get("/api/v1/admin/dashboard/summary")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.grossPaidRevenue").value(120.00));
        mockMvc.perform(get("/api/v1/admin/dashboard/analytics")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.paidOrders").value(1))
                .andExpect(jsonPath("$.payload.grossSales").value(120.00))
                .andExpect(jsonPath("$.payload.orderStatusCounts.DELIVERED").value(1));
        mockMvc.perform(get("/api/v1/admin/dashboard/top-products")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.length()").value(1))
                .andExpect(jsonPath("$.payload[0].productId").value(101))
                .andExpect(jsonPath("$.payload[0].unitsSold").value(2));

        // Delivered COD order is eligible for verified reviews and customer refund requests
        mockMvc.perform(post("/api/v1/products/101/reviews")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5.0,\"title\":\"Nice\",\"comment\":\"Good\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/orders/{orderId}/refund-request", orderId)
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "idem-cod-delivered-ref")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Size issue\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.status").value("REQUESTED"))
                .andExpect(jsonPath("$.payload.amount").value(120.00));

        // Admin re-enables Bakong KHQR without restart and customer places a KHQR order again
        mockMvc.perform(patch("/api/v1/admin/settings/payment-methods")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bakongKhqrEnabled": true,
                                  "cashOnDeliveryEnabled": true,
                                  "defaultPaymentMethod": "BAKONG_KHQR"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.defaultPaymentMethod").value("BAKONG_KHQR"));

        addToCart(customerToken, activeVariantAId, 1);
        mockMvc.perform(post("/api/v1/checkout/place-order")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "idem-bakong-recovered-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "shippingAddressId": "%s",
                                  "paymentMethod": "BAKONG_KHQR"
                                }
                                """.formatted(shippingAddressId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.status").value("PAYMENT_PENDING"))
                .andExpect(jsonPath("$.payload.paymentMethod").value("BAKONG_KHQR"))
                .andExpect(jsonPath("$.payload.paymentExpiresAt").isNotEmpty());
    }

    @Test
    void customerSelfCancelsCodOrderInProcessingRestocksVariantsAndFailsCodPayment() throws Exception {
        UUID customerId = UUID.randomUUID();
        String customerToken = "supabase-e2e-cod-cancel";
        stubSupabaseJwt(customerToken, customerId, "cod.cancel@example.com", "Cod Cancel");

        String shippingAddressId = createDefaultAddress(customerToken);
        addToCart(customerToken, activeVariantAId, 2);

        MvcResult orderResult = mockMvc.perform(post("/api/v1/checkout/place-order")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "idem-cod-cancel-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "shippingAddressId": "%s",
                                  "paymentMethod": "CASH_ON_DELIVERY"
                                }
                                """.formatted(shippingAddressId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.status").value("PROCESSING"))
                .andReturn();
        String orderId = readPayload(orderResult).path("orderId").asString();
        UUID orderUuid = UUID.fromString(orderId);
        assertEquals(3, currentVariantStock(activeVariantAId));

        mockMvc.perform(post("/api/v1/orders/{orderId}/cancel", orderId)
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"Changed my mind\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("CANCELLED"));

        assertEquals(5, currentVariantStock(activeVariantAId));
        assertEquals("FAILED", jdbcTemplate.queryForObject(
                "SELECT status FROM payment_transactions WHERE order_id = ?", String.class, orderUuid));
        assertEquals(1, jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM payment_status_history psh
                JOIN payment_transactions pt ON pt.id = psh.payment_id
                WHERE pt.order_id = ? AND psh.from_status = 'PENDING' AND psh.to_status = 'FAILED'
                  AND psh.source = 'CUSTOMER_CANCEL'
                """,
                Integer.class,
                orderUuid
        ));
    }

    @Test
    void catalogFiltersMatchColorSizeAndStockOnOneVariant() throws Exception {
        mockMvc.perform(get("/api/v1/catalog/colors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload[0]").value("Charcoal"))
                .andExpect(jsonPath("$.payload[1]").value("Ivory"));

        jdbcTemplate.update(
                """
                INSERT INTO product_variants (id, product_id, sku, color_name, color_hex, size, stock_quantity, is_active)
                VALUES (?, ?, 'MA-COAT-S', 'Ivory', '#FFFFF0', 'S', 0, TRUE)
                """,
                UUID.randomUUID(), productAId
        );
        assertProductCount(2, "colors", "Ivory");
        assertProductCount(1, "colors", "Ivory", "inStock", "true");
        assertProductCount(2, "colors", "Ivory", "colors", "Charcoal", "inStock", "true");
        // The coat has Ivory and it has M, but not an Ivory M.
        assertProductCount(0, "colors", "Ivory", "sizes", "M");
        assertProductCount(2, "inStock", "false");
    }

    private void assertProductCount(int expected, String... params) throws Exception {
        var request = get("/api/v1/catalog/products");
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(expected));
    }

    @Test
    void customerSwitchesUnpaidOrderToCashThenDeletesAccount() throws Exception {
        UUID customerId = UUID.randomUUID();
        String token = "supabase-e2e-self-service";
        stubSupabaseJwt(token, customerId, "self.service@example.com", "Self Service");
        String otherToken = "supabase-e2e-other";
        stubSupabaseJwt(otherToken, UUID.randomUUID(), "other@example.com", "Other");

        String addressId = createDefaultAddress(token);
        addToCart(token, activeVariantAId, 2);
        String orderId = placeOrder(token, addressId, "idem-switch").path("orderId").asString();
        UUID orderUuid = UUID.fromString(orderId);

        when(bakongApiClient.createDeepLink(anyString())).thenReturn("https://bakong.page.link/abc");
        when(bakongApiClient.checkTransactionByMd5(anyString())).thenReturn(new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.NOT_FOUND, 1, "Not found",
                null, null, null, null, null, null, null, null
        ));
        mockMvc.perform(post("/api/v1/payments/khqr/initiate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\": \"" + orderId + "\"}"))
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.payload.deepLink").value("https://bakong.page.link/abc"));

        mockMvc.perform(post("/api/v1/orders/{orderId}/pay-on-delivery", orderId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        // Twice, because a lost answer makes the app ask again.
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/v1/orders/{orderId}/pay-on-delivery", orderId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.payload.status").value("PROCESSING"))
                    .andExpect(jsonPath("$.payload.paymentMethod").value("CASH_ON_DELIVERY"))
                    .andExpect(jsonPath("$.payload.paymentExpiresAt").doesNotExist());
        }
        assertEquals(3, currentVariantStock(activeVariantAId));
        assertEquals("CONSUMED", jdbcTemplate.queryForObject(
                "SELECT status FROM inventory_reservations WHERE order_id = ?", String.class, orderUuid));
        assertEquals("FAILED", jdbcTemplate.queryForObject(
                "SELECT status FROM payment_transactions WHERE order_id = ? AND provider = 'BAKONG_KHQR'",
                String.class, orderUuid));
        assertEquals("PENDING", jdbcTemplate.queryForObject(
                "SELECT status FROM payment_transactions WHERE order_id = ? AND provider = 'CASH_ON_DELIVERY'",
                String.class, orderUuid));

        mockMvc.perform(delete("/api/v1/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("ACCOUNT_HAS_OPEN_ORDERS"));
        mockMvc.perform(post("/api/v1/orders/{orderId}/cancel", orderId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        addToCart(token, activeVariantAId, 1);

        // When Supabase fails, nothing may be lost.
        doThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ACCOUNT_DELETION_UNAVAILABLE", "Later"))
                .when(supabaseAuthAdminClient).deleteUser(customerId);
        mockMvc.perform(delete("/api/v1/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isServiceUnavailable());
        assertEquals("self.service@example.com", jdbcTemplate.queryForObject(
                "SELECT email FROM users WHERE id = ?", String.class, customerId));
        assertEquals(1, rowsOf("user_addresses", customerId));

        doNothing().when(supabaseAuthAdminClient).deleteUser(customerId);
        mockMvc.perform(delete("/api/v1/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT email, full_name, phone_number, is_active FROM users WHERE id = ?", customerId);
        assertEquals("deleted-" + customerId + "@deleted.invalid", row.get("email"));
        assertNull(row.get("full_name"));
        assertNull(row.get("phone_number"));
        assertEquals(false, row.get("is_active"));
        assertEquals(0, rowsOf("user_addresses", customerId));
        assertEquals(0, rowsOf("user_cart_items", customerId));

        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void googleOAuthProvisioningEditPreservationAndDeletionReSignupJourney() throws Exception {
        UUID userId1 = UUID.randomUUID();
        String token1 = "token-google-1";
        String email = "lina.google@gmail.com";
        String avatarUrl = "https://lh3.googleusercontent.com/a/lina";

        Jwt googleJwt1 = Jwt.withTokenValue(token1)
                .header("alg", "ES256")
                .subject(userId1.toString())
                .claim("email", email)
                .claim("app_metadata", Map.of("provider", "google", "providers", List.of("google")))
                .claim("user_metadata", Map.of(
                        "full_name", "Lina Google",
                        "picture", avatarUrl,
                        "email_verified", true,
                        "role", "ROLE_ADMIN"
                ))
                .issuedAt(Instant.now().minusSeconds(60))
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        when(jwtDecoder.decode(token1)).thenReturn(googleJwt1);

        // First login provisions Google customer with server-controlled ROLE_CUSTOMER
        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.id").value(userId1.toString()))
                .andExpect(jsonPath("$.payload.authProvider").value("GOOGLE"))
                .andExpect(jsonPath("$.payload.linkedProviders[0]").value("GOOGLE"))
                .andExpect(jsonPath("$.payload.fullName").value("Lina Google"))
                .andExpect(jsonPath("$.payload.avatarUrl").value(avatarUrl))
                .andExpect(jsonPath("$.payload.role").value("ROLE_CUSTOMER"));

        // Privilege escalation via user_metadata.role is blocked
        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + token1))
                .andExpect(status().isForbidden());

        // Customer edits display name; subsequent login preserves user edit
        mockMvc.perform(put("/api/v1/users/me")
                        .header("Authorization", "Bearer " + token1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Lina Edited"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.fullName").value("Lina Edited"));

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.fullName").value("Lina Edited"));

        // Account deletion removes Supabase auth user and deactivates/anonymizes local row
        doNothing().when(supabaseAuthAdminClient).deleteUser(userId1);
        mockMvc.perform(delete("/api/v1/users/me")
                        .header("Authorization", "Bearer " + token1))
                .andExpect(status().isNoContent());
        verify(supabaseAuthAdminClient).deleteUser(userId1);

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + token1))
                .andExpect(status().isUnauthorized());

        // Re-signup with the same Gmail and a new Supabase user ID provisions cleanly
        UUID userId2 = UUID.randomUUID();
        String token2 = "token-google-2";
        Jwt googleJwt2 = Jwt.withTokenValue(token2)
                .header("alg", "ES256")
                .subject(userId2.toString())
                .claim("email", email)
                .claim("app_metadata", Map.of("provider", "google", "providers", List.of("google")))
                .claim("user_metadata", Map.of(
                        "full_name", "Lina Google",
                        "picture", avatarUrl,
                        "email_verified", true
                ))
                .issuedAt(Instant.now().minusSeconds(60))
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        when(jwtDecoder.decode(token2)).thenReturn(googleJwt2);

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + token2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.id").value(userId2.toString()))
                .andExpect(jsonPath("$.payload.authProvider").value("GOOGLE"))
                .andExpect(jsonPath("$.payload.active").value(true));
    }

    @Test
    void oldQrIsCheckedAgainAfterASwitchToCashWhileBakongWasDown() throws Exception {
        String token = "supabase-e2e-late-qr";
        stubSupabaseJwt(token, UUID.randomUUID(), "late.qr@example.com", "Late Qr");
        String addressId = createDefaultAddress(token);
        UUID paidLate = switchToCashWhileBakongIsDown(token, addressId, "late-paid");
        UUID neverPaid = switchToCashWhileBakongIsDown(token, addressId, "late-unpaid");
        UUID paidTwice = switchToCashWhileBakongIsDown(token, addressId, "late-twice");
        UUID cancelled = switchToCashWhileBakongIsDown(token, addressId, "late-cancelled");
        jdbcTemplate.update("UPDATE orders SET status = 'DELIVERED' WHERE id = ?", paidTwice);
        jdbcTemplate.update("UPDATE payment_transactions SET status = 'PAID' WHERE order_id = ? AND provider = 'CASH_ON_DELIVERY'",
                paidTwice);
        mockMvc.perform(post("/api/v1/orders/{orderId}/cancel", cancelled).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        // Bakong is still down, and the QRs can still be paid until they expire.
        clearInvocations(bakongApiClient);
        paymentExpiryService.processExpiredOrders(Instant.now());
        verify(bakongApiClient, never()).checkTransactionByMd5(anyString());
        Instant afterExpiry = Instant.now().plusSeconds(3600);
        paymentExpiryService.processExpiredOrders(afterExpiry);
        assertEquals("FAILED", paymentStatus(paidLate, "BAKONG_KHQR"));
        assertEquals("CASH_ON_DELIVERY", paymentMethod(paidLate));

        doReturn(new BakongTransactionCheckResult(BakongTransactionCheckResult.Outcome.NOT_FOUND, 1, "Not found",
                null, null, null, null, null, null, null, null
        )).when(bakongApiClient).checkTransactionByMd5(anyString());
        for (UUID orderId : List.of(paidLate, paidTwice, cancelled)) {
            Map<String, Object> qr = jdbcTemplate.queryForMap(
                    "SELECT khqr_md5, amount FROM payment_transactions WHERE order_id = ? AND provider = 'BAKONG_KHQR'", orderId);
            doReturn(new BakongTransactionCheckResult(BakongTransactionCheckResult.Outcome.PAID, 0, "Success",
                    "tx-" + orderId, "dara@aclb", "ma_atelier@bkrt", "USD", (BigDecimal) qr.get("amount"), null, null, null
            )).when(bakongApiClient).checkTransactionByMd5((String) qr.get("khqr_md5"));
        }
        paymentExpiryService.processExpiredOrders(afterExpiry);

        assertEquals("PAID", paymentStatus(paidLate, "BAKONG_KHQR"));
        assertEquals("FAILED", paymentStatus(paidLate, "CASH_ON_DELIVERY"));
        mockMvc.perform(get("/api/v1/orders/{orderId}", paidLate).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("PROCESSING"))
                .andExpect(jsonPath("$.payload.paymentMethod").value("BAKONG_KHQR"))
                .andExpect(jsonPath("$.payload.paymentTransactionId").value("tx-" + paidLate))
                .andExpect(jsonPath("$.payload.statusHistory[?(@.toStatus == 'PAID')]").isNotEmpty());

        assertEquals("EXPIRED", paymentStatus(neverPaid, "BAKONG_KHQR"));
        assertEquals("PENDING", paymentStatus(neverPaid, "CASH_ON_DELIVERY"));
        assertEquals("CASH_ON_DELIVERY", paymentMethod(neverPaid));

        assertEquals("PAID", paymentStatus(paidTwice, "CASH_ON_DELIVERY"));
        assertEquals("FAILED", paymentStatus(paidTwice, "BAKONG_KHQR"));
        assertEquals(1, refundNotes(paidTwice));
        assertEquals("PAID", paymentStatus(cancelled, "BAKONG_KHQR"));
        assertEquals(1, refundNotes(cancelled));

        // Every QR has its answer now.
        clearInvocations(bakongApiClient);
        paymentExpiryService.processExpiredOrders(afterExpiry);
        verify(bakongApiClient, never()).checkTransactionByMd5(anyString());
    }

    private UUID switchToCashWhileBakongIsDown(String token, String addressId, String key) throws Exception {
        addToCart(token, activeVariantAId, 1);
        String orderId = placeOrder(token, addressId, key).path("orderId").asString();
        mockMvc.perform(post("/api/v1/payments/khqr/initiate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\": \"" + orderId + "\"}"))
                .andExpect(status().is2xxSuccessful());
        doThrow(new PaymentProviderException("Bakong down")).when(bakongApiClient).checkTransactionByMd5(anyString());
        mockMvc.perform(post("/api/v1/orders/{orderId}/pay-on-delivery", orderId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.paymentMethod").value("CASH_ON_DELIVERY"));
        return UUID.fromString(orderId);
    }

    private String paymentStatus(UUID orderId, String provider) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM payment_transactions WHERE order_id = ? AND provider = ?", String.class, orderId, provider);
    }

    private String paymentMethod(UUID orderId) {
        return jdbcTemplate.queryForObject("SELECT payment_method FROM orders WHERE id = ?", String.class, orderId);
    }

    private int refundNotes(UUID orderId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM order_status_history WHERE order_id = ? AND note LIKE '%must be refunded%'",
                Integer.class, orderId);
        return count != null ? count : 0;
    }

    private int rowsOf(String table, UUID userId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE user_id = ?", Integer.class, userId);
        return count != null ? count : 0;
    }

    private void stubSupabaseJwt(String token, UUID customerId, String email, String fullName) {
        Jwt jwt = Jwt.withTokenValue(token)
                .header("alg", "ES256")
                .subject(customerId.toString())
                .claim("email", email)
                .claim("user_metadata", Map.of("full_name", fullName, "phone_number", "+85512345678"))
                .issuedAt(Instant.now().minusSeconds(60))
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        when(jwtDecoder.decode(token)).thenReturn(jwt);
    }

    private String createDefaultAddress(String jwtToken) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/address")
                        .header("Authorization", "Bearer " + jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "label": "Home",
                                  "recipientName": "Sok Dara",
                                  "phone": "+85512345678",
                                  "street": "Street 271",
                                  "city": "Phnom Penh",
                                  "country": "Cambodia"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        return readPayload(result).path("id").asString();
    }

    private void addToCart(String jwtToken, UUID variantId, int quantity) throws Exception {
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + jwtToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantId\": \"" + variantId + "\", \"quantity\": " + quantity + "}"))
                .andExpect(status().isCreated());
    }

    private JsonNode placeOrder(String jwtToken, String shippingAddressId, String idempotencyKey) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/checkout/place-order")
                        .header("Authorization", "Bearer " + jwtToken)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shippingAddressId\": \"" + shippingAddressId + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return readPayload(result);
    }

    private JsonNode readPayload(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.path("payload");
    }

    private int currentVariantStock(UUID variantId) {
        Integer stock = jdbcTemplate.queryForObject(
                "SELECT stock_quantity FROM product_variants WHERE id = ?",
                Integer.class,
                variantId
        );
        return stock != null ? stock : 0;
    }
}
