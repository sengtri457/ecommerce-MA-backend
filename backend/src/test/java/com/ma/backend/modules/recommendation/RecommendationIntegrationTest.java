package com.ma.backend.modules.recommendation;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.core.io.ClassPathResource;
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
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"app.security.mode=supabase-jwt"})
@ActiveProfiles("test")
class RecommendationIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private MockMvc mockMvc;

    private UUID deptWomen;
    private UUID deptMen;
    private UUID catOuterwear;
    private UUID catShoes;
    private UUID catBags;
    private UUID catMenClothing;
    private UUID subCoats;
    private UUID subTrench;
    private UUID subBoots;
    private UUID subTotes;
    private UUID subMenJackets;

    private UUID customerId;
    private String customerToken;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .addFilters(springSecurityFilterChain)
                .build();

        cacheManager.getCacheNames().forEach(name -> {
            Cache cache = cacheManager.getCache(name);
            if (cache != null) {
                cache.clear();
            }
        });

        new ResourceDatabasePopulator(new ClassPathResource("sql/ecommerce-e2e-schema.sql"))
                .execute(dataSource);

        deptWomen = UUID.randomUUID();
        deptMen = UUID.randomUUID();
        catOuterwear = UUID.randomUUID();
        catShoes = UUID.randomUUID();
        catBags = UUID.randomUUID();
        catMenClothing = UUID.randomUUID();
        subCoats = UUID.randomUUID();
        subTrench = UUID.randomUUID();
        subBoots = UUID.randomUUID();
        subTotes = UUID.randomUUID();
        subMenJackets = UUID.randomUUID();

        jdbcTemplate.update("INSERT INTO departments (id, slug, name, display_order) VALUES (?, 'women', 'Women', 1)", deptWomen);
        jdbcTemplate.update("INSERT INTO departments (id, slug, name, display_order) VALUES (?, 'men', 'Men', 2)", deptMen);

        jdbcTemplate.update("INSERT INTO categories (id, department_id, slug, name, display_order) VALUES (?, ?, 'outerwear', 'Outerwear', 1)", catOuterwear, deptWomen);
        jdbcTemplate.update("INSERT INTO categories (id, department_id, slug, name, display_order) VALUES (?, ?, 'shoes', 'Shoes', 2)", catShoes, deptWomen);
        jdbcTemplate.update("INSERT INTO categories (id, department_id, slug, name, display_order) VALUES (?, ?, 'bags', 'Bags', 3)", catBags, deptWomen);
        jdbcTemplate.update("INSERT INTO categories (id, department_id, slug, name, display_order) VALUES (?, ?, 'jackets', 'Jackets', 1)", catMenClothing, deptMen);

        jdbcTemplate.update("INSERT INTO subcategories (id, category_id, slug, name) VALUES (?, ?, 'coats', 'Coats')", subCoats, catOuterwear);
        jdbcTemplate.update("INSERT INTO subcategories (id, category_id, slug, name) VALUES (?, ?, 'trench', 'Trench')", subTrench, catOuterwear);
        jdbcTemplate.update("INSERT INTO subcategories (id, category_id, slug, name) VALUES (?, ?, 'boots', 'Boots')", subBoots, catShoes);
        jdbcTemplate.update("INSERT INTO subcategories (id, category_id, slug, name) VALUES (?, ?, 'totes', 'Totes')", subTotes, catBags);
        jdbcTemplate.update("INSERT INTO subcategories (id, category_id, slug, name) VALUES (?, ?, 'men-jackets', 'Men Jackets')", subMenJackets, catMenClothing);

        // Eligible products
        insertProduct(101, subCoats, "Cashmere Coat", "MA Atelier", "120.00", "4.8", true, true, null);
        insertImage(101, "https://cdn.ma.test/101-2.jpg", 2);
        insertImage(101, "https://cdn.ma.test/101-1.jpg", 1);
        insertVariant(101, "SKU-101-A", 5, true, null);
        insertVariant(101, "SKU-101-INACTIVE", 10, false, null);
        insertVariant(101, "SKU-101-DEL", 10, true, Instant.now());

        insertProduct(102, subCoats, "Wool Overcoat", "MA Atelier", "130.00", "4.7", false, true, null);
        insertVariant(102, "SKU-102-A", 4, true, null);

        insertProduct(103, subCoats, "Belted Coat", "MA Atelier", "115.00", "4.6", false, true, null);
        insertVariant(103, "SKU-103-A", 3, true, null);

        insertProduct(104, subCoats, "Cropped Coat", "MA Atelier", "110.00", "4.5", false, true, null);
        insertVariant(104, "SKU-104-A", 2, true, null);

        insertProduct(105, subCoats, "Peacoat", "MA Atelier", "125.00", "4.4", false, true, null);
        insertVariant(105, "SKU-105-A", 6, true, null);

        insertProduct(106, subTrench, "Classic Trench", "Other", "180.00", "4.6", false, true, null);
        insertVariant(106, "SKU-106-A", 7, true, null);

        insertProduct(107, subBoots, "Chelsea Boots", "MA Atelier", "40.00", "4.9", true, true, null);
        insertVariant(107, "SKU-107-A", 8, true, null);

        insertProduct(108, subTotes, "Leather Tote", "Atelier Bag", "95.00", "4.5", false, true, null);
        insertVariant(108, "SKU-108-A", 5, true, null);

        insertProduct(109, subMenJackets, "Field Jacket", "Nord", "140.00", "4.7", true, true, null);
        insertVariant(109, "SKU-109-A", 5, true, null);

        // Ineligible products (must never appear in feeds)
        insertProduct(201, subCoats, "Out Of Stock Coat", "MA Atelier", "120.00", "5.0", true, true, null);
        insertVariant(201, "SKU-201-A", 0, true, null);

        insertProduct(202, subCoats, "Inactive Product Coat", "MA Atelier", "120.00", "5.0", true, false, null);
        insertVariant(202, "SKU-202-A", 10, true, null);

        insertProduct(203, subCoats, "Deleted Product Coat", "MA Atelier", "120.00", "5.0", true, true, Instant.now());
        insertVariant(203, "SKU-203-A", 10, true, null);

        insertProduct(204, subCoats, "Only Inactive Variant Coat", "MA Atelier", "120.00", "5.0", true, true, null);
        insertVariant(204, "SKU-204-A", 10, false, null);

        customerId = UUID.randomUUID();
        customerToken = "valid-customer-jwt";
        stubJwt(customerToken, customerId, "buyer@example.com");
        jdbcTemplate.update(
                "INSERT INTO users (id, email, full_name, role, is_active) VALUES (?, ?, ?, ?, ?)",
                customerId, "buyer@example.com", "Dara Buyer", "ROLE_CUSTOMER", true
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
    void securityAndPersistenceWorkForGuestAndAuthenticatedCallers() throws Exception {
        // Guest GET routes succeed
        mockMvc.perform(get("/api/v1/recommendations/for-you"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.strategy").value("TRENDING_FALLBACK"));

        mockMvc.perform(get("/api/v1/recommendations/products/101/similar"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/recommendations/cart-cross-sell"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.items").isEmpty());

        // POST /views requires authentication
        mockMvc.perform(post("/api/v1/recommendations/views")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":101}"))
                .andExpect(status().isUnauthorized());

        // Authenticated repeated views increment view_count atomically
        mockMvc.perform(post("/api/v1/recommendations/views")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":101}"))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/recommendations/views")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":101}"))
                .andExpect(status().isNoContent());

        Integer viewCount = jdbcTemplate.queryForObject(
                "SELECT view_count FROM user_product_views WHERE user_id = ? AND product_id = 101",
                Integer.class,
                customerId
        );
        assertEquals(2, viewCount);

        // Guest event stores NULL user_id and session_key
        mockMvc.perform(post("/api/v1/recommendations/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "surface": "HOME_FOR_YOU",
                                  "eventType": "IMPRESSION",
                                  "productId": 101,
                                  "strategy": "TRENDING_FALLBACK",
                                  "position": 0,
                                  "sessionKey": "guest-sess-1"
                                }
                                """))
                .andExpect(status().isAccepted());

        Map<String, Object> guestEvent = jdbcTemplate.queryForMap(
                "SELECT user_id, session_key FROM recommendation_events WHERE session_key = 'guest-sess-1'"
        );
        assertNull(guestEvent.get("user_id"));
        assertEquals("guest-sess-1", guestEvent.get("session_key"));

        // Authenticated event stores user_id from JWT
        mockMvc.perform(post("/api/v1/recommendations/events")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "surface": "PRODUCT_SIMILAR",
                                  "eventType": "CLICK",
                                  "productId": 102,
                                  "sourceProductId": 101,
                                  "strategy": "SIMILAR",
                                  "position": 1
                                }
                                """))
                .andExpect(status().isAccepted());

        UUID recordedUserId = jdbcTemplate.queryForObject(
                "SELECT user_id FROM recommendation_events WHERE product_id = 102",
                UUID.class
        );
        assertEquals(customerId, recordedUserId);
    }

    @Test
    void feedsEnforceEligibilityHydrateOrderedImagesActiveVariantsAndRespectSignals() throws Exception {
        // Seed a co-purchase order (101 + 107) for another shopper
        UUID otherBuyer = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO users (id, email, full_name, role, is_active) VALUES (?, ?, ?, ?, ?)",
                otherBuyer, "other@example.com", "Other Buyer", "ROLE_CUSTOMER", true
        );
        createOrderWithItems(otherBuyer, "ORD-COPURCH-1", "PAID", Instant.now().minus(Duration.ofDays(3)), List.of(101, 107));

        // Seed customer signals: wishlist 101, multi-variant cart 102, recent in-flight PROCESSING order 103
        jdbcTemplate.update("INSERT INTO user_wishlist (user_id, product_id) VALUES (?, 101)", customerId);
        UUID variant102 = jdbcTemplate.queryForObject(
                "SELECT id FROM product_variants WHERE sku = 'SKU-102-A'", UUID.class);
        UUID variant102b = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO product_variants (id, product_id, sku, color_name, color_hex, size, stock_quantity, is_active)
                VALUES (?, 102, 'SKU-102-B', 'Ivory', '#FFFFF0', 'L', 3, TRUE)
                """, variant102b);
        jdbcTemplate.update(
                "INSERT INTO user_cart_items (id, user_id, variant_id, quantity, is_selected) VALUES (?, ?, ?, 1, TRUE)",
                UUID.randomUUID(), customerId, variant102
        );
        jdbcTemplate.update(
                "INSERT INTO user_cart_items (id, user_id, variant_id, quantity, is_selected) VALUES (?, ?, ?, 1, TRUE)",
                UUID.randomUUID(), customerId, variant102b
        );
        createOrderWithItems(customerId, "ORD-CUST-1", "PROCESSING", Instant.now().minus(Duration.ofDays(5)), List.of(103));

        // 1. PRODUCT_SIMILAR for deleted/inactive returns 404
        mockMvc.perform(get("/api/v1/recommendations/products/202/similar"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/recommendations/products/203/similar"))
                .andExpect(status().isNotFound());

        // 2. PRODUCT_SIMILAR for 101 excludes self & ineligible, enforces diversity cap of 3
        MvcResult similarRes = mockMvc.perform(get("/api/v1/recommendations/products/101/similar").param("limit", "6"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode similarItems = objectMapper.readTree(similarRes.getResponse().getContentAsString())
                .path("payload").path("items");
        List<Integer> similarIds = extractProductIds(similarItems);
        assertFalse(similarIds.contains(101));
        assertFalse(similarIds.contains(201));
        assertFalse(similarIds.contains(202));
        assertFalse(similarIds.contains(203));
        assertFalse(similarIds.contains(204));
        assertTrue(similarIds.contains(107)); // co-purchased boots
        assertTrue(similarIds.contains(106)); // same category trench

        // 3. HOME_FOR_YOU personalizes, excludes cart (102) & 30d purchase (103) & explicit exclude (104), hydrates 101
        MvcResult forYouRes = mockMvc.perform(get("/api/v1/recommendations/for-you")
                        .header("Authorization", "Bearer " + customerToken)
                        .param("limit", "8")
                        .param("departmentId", deptWomen.toString())
                        .param("excludeProductIds", "104"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.strategy").value("HYBRID"))
                .andReturn();
        JsonNode forYouItems = objectMapper.readTree(forYouRes.getResponse().getContentAsString())
                .path("payload").path("items");
        List<Integer> forYouIds = extractProductIds(forYouItems);
        assertFalse(forYouIds.contains(102));
        assertFalse(forYouIds.contains(103));
        assertFalse(forYouIds.contains(104));
        assertFalse(forYouIds.contains(109)); // Men department excluded
        assertFalse(forYouIds.contains(201));
        assertFalse(forYouIds.contains(202));
        assertFalse(forYouIds.contains(203));
        assertFalse(forYouIds.contains(204));

        // Verify hydration of product 101: ordered images, only active non-deleted variant, subcategory present
        JsonNode product101 = findProductNode(forYouItems, 101);
        assertNotNull(product101);
        assertEquals("https://cdn.ma.test/101-1.jpg", product101.path("images").get(0).path("imageUrl").asString());
        assertEquals("https://cdn.ma.test/101-2.jpg", product101.path("images").get(1).path("imageUrl").asString());
        assertEquals(1, product101.path("variants").size());
        assertEquals("SKU-101-A", product101.path("variants").get(0).path("sku").asString());
        assertEquals("coats", product101.path("subcategory").path("slug").asString());

        // 3b. In-flight PROCESSING order alone still drives HOME_FOR_YOU personalization
        insertProduct(110, subMenJackets, "Utility Overshirt", "Nord", "135.00", "4.6", false, true, null);
        insertVariant(110, "SKU-110-A", 4, true, null);
        UUID processingBuyer = UUID.randomUUID();
        String processingToken = "processing-buyer-jwt";
        stubJwt(processingToken, processingBuyer, "processing@example.com");
        jdbcTemplate.update(
                "INSERT INTO users (id, email, full_name, role, is_active) VALUES (?, ?, ?, ?, ?)",
                processingBuyer, "processing@example.com", "Processing Buyer", "ROLE_CUSTOMER", true
        );
        createOrderWithItems(processingBuyer, "ORD-PROC-ONLY", "PROCESSING", Instant.now().minus(Duration.ofDays(2)), List.of(109));
        MvcResult procRes = mockMvc.perform(get("/api/v1/recommendations/for-you")
                        .header("Authorization", "Bearer " + processingToken)
                        .param("limit", "4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.strategy").value("HYBRID"))
                .andReturn();
        List<Integer> procIds = extractProductIds(
                objectMapper.readTree(procRes.getResponse().getContentAsString()).path("payload").path("items")
        );
        assertFalse(procIds.contains(109));
        assertTrue(procIds.contains(110));

        // 4. Guest recentProductIds personalizes HOME_FOR_YOU
        mockMvc.perform(get("/api/v1/recommendations/for-you")
                        .param("recentProductIds", "109")
                        .param("limit", "4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.strategy").value("HYBRID"));

        // 5. BAG_CROSS_SELL excludes cart item (102) and ranks complementary/co-purchase items
        MvcResult bagRes = mockMvc.perform(get("/api/v1/recommendations/cart-cross-sell")
                        .header("Authorization", "Bearer " + customerToken)
                        .param("limit", "4"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode bagItems = objectMapper.readTree(bagRes.getResponse().getContentAsString())
                .path("payload").path("items");
        List<Integer> bagIds = extractProductIds(bagItems);
        assertFalse(bagIds.contains(102));
        assertTrue(bagIds.contains(107));
    }

    @Test
    void openApiDocsExposeAllRecommendationEndpoints() throws Exception {
        MvcResult result = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode paths = objectMapper.readTree(result.getResponse().getContentAsString()).path("paths");

        assertTrue(paths.has("/api/v1/recommendations/for-you"));
        assertTrue(paths.has("/api/v1/recommendations/products/{productId}/similar"));
        assertTrue(paths.has("/api/v1/recommendations/cart-cross-sell"));
        assertTrue(paths.has("/api/v1/recommendations/views"));
        assertTrue(paths.has("/api/v1/recommendations/events"));
    }

    private void insertProduct(
            int id,
            UUID subcategoryId,
            String title,
            String brand,
            String price,
            String rating,
            boolean featured,
            boolean active,
            Instant deletedAt
    ) {
        jdbcTemplate.update("""
                INSERT INTO products (id, uuid_id, subcategory_id, title, brand, base_price, original_price,
                                      discount_percent, rating, review_count, is_new, is_featured, is_active, deleted_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, 1, TRUE, ?, ?, ?)
                """,
                id,
                UUID.randomUUID(),
                subcategoryId,
                title,
                brand,
                new BigDecimal(price),
                new BigDecimal(price),
                new BigDecimal(rating),
                featured,
                active,
                deletedAt != null ? Timestamp.from(deletedAt) : null
        );
    }

    private void insertImage(int productId, String url, int order) {
        jdbcTemplate.update(
                "INSERT INTO product_images (id, product_id, image_url, display_order) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), productId, url, order
        );
    }

    private void insertVariant(int productId, String sku, int stock, boolean active, Instant deletedAt) {
        jdbcTemplate.update("""
                INSERT INTO product_variants (id, product_id, sku, color_name, color_hex, size, stock_quantity, is_active, deleted_at)
                VALUES (?, ?, ?, 'Black', '#000000', 'M', ?, ?, ?)
                """,
                UUID.randomUUID(),
                productId,
                sku,
                stock,
                active,
                deletedAt != null ? Timestamp.from(deletedAt) : null
        );
    }

    private void createOrderWithItems(UUID buyerId, String orderNumber, String status, Instant createdAt, List<Integer> productIds) {
        UUID orderId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO orders (id, order_number, customer_id, status, subtotal, shipping_fee, discount_amount, total_amount,
                                    recipient_name, recipient_phone, shipping_street, shipping_city, created_at)
                VALUES (?, ?, ?, ?, 100.00, 0.00, 0.00, 100.00, 'Test', '012345678', 'St 1', 'Phnom Penh', ?)
                """,
                orderId, orderNumber, buyerId, status, Timestamp.from(createdAt)
        );
        for (Integer productId : productIds) {
            UUID variantId = jdbcTemplate.queryForObject(
                    "SELECT id FROM product_variants WHERE product_id = ? AND is_active = TRUE AND deleted_at IS NULL LIMIT 1",
                    UUID.class,
                    productId
            );
            jdbcTemplate.update("""
                    INSERT INTO order_items (id, order_id, product_id, variant_id, snapshot_title, snapshot_brand,
                                             snapshot_color, snapshot_size, snapshot_unit_price, quantity)
                    VALUES (?, ?, ?, ?, 'Title', 'Brand', 'Black', 'M', 50.00, 1)
                    """,
                    UUID.randomUUID(), orderId, productId, variantId
            );
        }
    }

    private List<Integer> extractProductIds(JsonNode itemsNode) {
        return itemsNode.valueStream()
                .map(node -> node.path("product").path("id").asInt())
                .toList();
    }

    private JsonNode findProductNode(JsonNode itemsNode, int productId) {
        for (JsonNode item : itemsNode) {
            JsonNode product = item.path("product");
            if (product.path("id").asInt() == productId) {
                return product;
            }
        }
        return null;
    }

    private void stubJwt(String token, UUID userId, String email) {
        Jwt jwt = new Jwt(
                token,
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "ES256"),
                Map.of("sub", userId.toString(), "email", email)
        );
        when(jwtDecoder.decode(token)).thenReturn(jwt);
    }
}
