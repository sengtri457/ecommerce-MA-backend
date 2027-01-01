package com.ma.backend.e2e;

import com.ma.backend.config.RequestIdFilter;
import com.ma.backend.modules.payment.client.BakongApiClient;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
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
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"app.security.mode=supabase-jwt"})
@ActiveProfiles("test")
class StorefrontAndAdminJourneyIntegrationTest {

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

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private BakongApiClient bakongApiClient;

    private MockMvc mockMvc;

    private Integer productAId;
    private UUID variantAId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .addFilters(requestIdFilter, springSecurityFilterChain)
                .build();

        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(
                new ClassPathResource("sql/ecommerce-e2e-schema.sql")
        );
        populator.execute(dataSource);

        UUID departmentId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID subcategoryId = UUID.randomUUID();
        productAId = 101;
        variantAId = UUID.randomUUID();

        jdbcTemplate.update(
                "INSERT INTO departments (id, slug, name, display_order) VALUES (?, ?, ?, ?)",
                departmentId, "women", "Women", 1
        );
        jdbcTemplate.update(
                "INSERT INTO categories (id, department_id, slug, name, display_order) VALUES (?, ?, ?, ?, ?)",
                categoryId, departmentId, "outerwear", "Outerwear", 1
        );
        jdbcTemplate.update(
                "INSERT INTO subcategories (id, category_id, slug, name) VALUES (?, ?, ?, ?)",
                subcategoryId, categoryId, "coats", "Coats"
        );
        jdbcTemplate.update("""
                INSERT INTO products (id, uuid_id, subcategory_id, title, brand, description, base_price, original_price,
                                      discount_percent, rating, review_count, is_new, is_featured, is_active)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                productAId, UUID.randomUUID(), subcategoryId,
                "Cashmere Coat", "MA Atelier", "Fine tailored cashmere.",
                new BigDecimal("120.00"), new BigDecimal("150.00"),
                20, new BigDecimal("5.0"), 0, true, true, true
        );
        jdbcTemplate.update(
                "INSERT INTO product_images (id, product_id, image_url, display_order) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), productAId, "https://cdn.example.com/coat-front.jpg", 0
        );
        jdbcTemplate.update("""
                INSERT INTO product_variants (id, product_id, sku, color_name, color_hex, size, stock_quantity, is_active)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                variantAId, productAId, "MA-COAT-M", "Noir", "#111111", "M", 10, true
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
    void customerWishlistAndVerifiedPurchaseReviewsLifecycle() throws Exception {
        UUID buyerId = UUID.randomUUID();
        UUID nonBuyerId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();

        String buyerToken = "buyer-token";
        String nonBuyerToken = "non-buyer-token";
        String adminToken = "admin-token";

        stubJwt(buyerToken, buyerId, "buyer@example.com");
        stubJwt(nonBuyerToken, nonBuyerId, "nonbuyer@example.com");
        stubJwt(adminToken, adminId, "admin@example.com");

        insertUser(buyerId, "buyer@example.com", "Dara Buyer", "ROLE_CUSTOMER");
        insertUser(nonBuyerId, "nonbuyer@example.com", "Nika Visitor", "ROLE_CUSTOMER");
        insertUser(adminId, "admin@example.com", "MA Admin", "ROLE_ADMIN");

        // 1. Wishlist flow: add, check, paginate, idempotent add, remove
        mockMvc.perform(post("/api/v1/wishlist/" + productAId)
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.productId").value(productAId))
                .andExpect(jsonPath("$.payload.inStock").value(true));

        mockMvc.perform(get("/api/v1/wishlist/check/" + productAId)
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.inWishlist").value(true));

        mockMvc.perform(get("/api/v1/wishlist")
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.payload[0].title").value("Cashmere Coat"))
                .andExpect(jsonPath("$.payload[0].variants[0].id").value(variantAId.toString()))
                .andExpect(jsonPath("$.payload[0].variants[0].size").value("M"));

        // Verify live profile counts while wishlist=1, orders=0, addresses=0
        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.wishlistCount").value(1))
                .andExpect(jsonPath("$.payload.ordersCount").value(0))
                .andExpect(jsonPath("$.payload.addressesCount").value(0));

        // Verify review eligibility status before purchasing
        mockMvc.perform(get("/api/v1/products/" + productAId + "/reviews/me")
                        .header("Authorization", "Bearer " + nonBuyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.eligibleToReview").value(false))
                .andExpect(jsonPath("$.payload.hasReviewed").value(false));

        mockMvc.perform(delete("/api/v1/wishlist/" + productAId)
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/wishlist/check/" + productAId)
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.inWishlist").value(false));

        // 2. Non-buyer or PAYMENT_PENDING buyer cannot review -> 403 Forbidden
        String reviewBody = objectMapper.writeValueAsString(Map.of(
                "rating", new BigDecimal("4.5"),
                "title", "Tailoring perfection",
                "comment", "Clean drape and soft wool."
        ));

        mockMvc.perform(post("/api/v1/products/" + productAId + "/reviews")
                        .header("Authorization", "Bearer " + nonBuyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reviewBody))
                .andExpect(status().isForbidden());

        insertOrderWithItem(buyerId, "MA-PEND-1", "PAYMENT_PENDING", new BigDecimal("120.00"), Instant.now());
        mockMvc.perform(post("/api/v1/products/" + productAId + "/reviews")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reviewBody))
                .andExpect(status().isForbidden());

        // 3. PAID order grants review permission; duplicate triggers 409 Conflict
        insertOrderWithItem(buyerId, "MA-PAID-1", "PAID", new BigDecimal("120.00"), Instant.now());

        mockMvc.perform(get("/api/v1/products/" + productAId + "/reviews/me")
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.eligibleToReview").value(true))
                .andExpect(jsonPath("$.payload.hasReviewed").value(false));

        MvcResult reviewResult = mockMvc.perform(post("/api/v1/products/" + productAId + "/reviews")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reviewBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.verifiedPurchase").value(true))
                .andExpect(jsonPath("$.payload.rating").value(4.5))
                .andReturn();

        mockMvc.perform(get("/api/v1/products/" + productAId + "/reviews/me")
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.eligibleToReview").value(true))
                .andExpect(jsonPath("$.payload.hasReviewed").value(true))
                .andExpect(jsonPath("$.payload.review.rating").value(4.5));

        JsonNode createdReview = objectMapper.readTree(reviewResult.getResponse().getContentAsString()).get("payload");
        String reviewId = createdReview.get("id").asString();

        mockMvc.perform(post("/api/v1/products/" + productAId + "/reviews")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reviewBody))
                .andExpect(status().isConflict());

        // 4. Public listing & summary reflect synced rating
        mockMvc.perform(get("/api/v1/catalog/products/" + productAId + "/reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.payload[0].verifiedPurchase").value(true));

        mockMvc.perform(get("/api/v1/catalog/products/" + productAId + "/reviews/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.reviewCount").value(1))
                .andExpect(jsonPath("$.payload.averageRating").value(4.5));

        // 5. Cross-user update blocked; owner update works; admin moderation deletes review and resets summary
        mockMvc.perform(put("/api/v1/products/" + productAId + "/reviews/" + reviewId)
                        .header("Authorization", "Bearer " + nonBuyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reviewBody))
                .andExpect(status().isForbidden());

        String updatedBody = objectMapper.writeValueAsString(Map.of(
                "rating", new BigDecimal("5.0"),
                "title", "Worth every dollar",
                "comment", "Updated after wearing."
        ));
        mockMvc.perform(put("/api/v1/products/" + productAId + "/reviews/" + reviewId)
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatedBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.rating").value(5.0));

        mockMvc.perform(get("/api/v1/admin/reviews")
                        .header("Authorization", "Bearer " + nonBuyerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/reviews")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(delete("/api/v1/admin/reviews/" + reviewId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/catalog/products/" + productAId + "/reviews/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.reviewCount").value(0))
                .andExpect(jsonPath("$.payload.averageRating").value(0.0));
    }

    @Test
    void adminPromotionValidateCheckoutRedeemCancelReleaseAndReapplyFlow() throws Exception {
        UUID customerId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        String customerToken = "promo-customer";
        String adminToken = "promo-admin";

        stubJwt(customerToken, customerId, "shopper@example.com");
        stubJwt(adminToken, adminId, "admin2@example.com");
        insertUser(customerId, "shopper@example.com", "Sophea Buyer", "ROLE_CUSTOMER");
        insertUser(adminId, "admin2@example.com", "Admin User", "ROLE_ADMIN");

        // Non-admin blocked from creating promotion
        String createPromoJson = objectMapper.writeValueAsString(Map.of(
                "code", "VIP20",
                "discountType", "PERCENTAGE",
                "discountValue", new BigDecimal("20.00"),
                "minOrderAmount", new BigDecimal("50.00"),
                "maxDiscountAmount", new BigDecimal("30.00"),
                "maxUsage", 5,
                "maxUsagePerUser", 1,
                "isActive", true
        ));
        mockMvc.perform(post("/api/v1/admin/promotions")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPromoJson))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/admin/promotions")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPromoJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.code").value("VIP20"));

        // Customer adds shipping address + item ($120 -> 20% = $24 <= $30 cap)
        String addressJson = objectMapper.writeValueAsString(Map.of(
                "label", "Home",
                "recipientName", "Sophea Buyer",
                "phone", "+85512000111",
                "street", "House 5, St 310",
                "city", "Phnom Penh",
                "country", "Cambodia",
                "isDefault", true
        ));
        MvcResult addrRes = mockMvc.perform(post("/api/v1/address")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressJson))
                .andExpect(status().isCreated())
                .andReturn();
        String addressId = objectMapper.readTree(addrRes.getResponse().getContentAsString())
                .get("payload").get("id").asString();

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "variantId", variantAId.toString(),
                                "quantity", 1
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.items[0].originalPrice").value(150.00));

        // Select-all toggles cart selection atomically
        mockMvc.perform(patch("/api/v1/cart/select-all")
                        .param("selected", "false")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.selectedQuantity").value(0))
                .andExpect(jsonPath("$.payload.estimatedSubtotal").value(0.00));

        mockMvc.perform(patch("/api/v1/cart/select-all")
                        .param("selected", "true")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.selectedQuantity").value(1))
                .andExpect(jsonPath("$.payload.estimatedSubtotal").value(120.00));

        // Validate promo endpoint
        mockMvc.perform(post("/api/v1/promotions/validate")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", "vip20"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.valid").value(true))
                .andExpect(jsonPath("$.payload.discountAmount").value(24.00));

        // Checkout preview applies $24 discount
        mockMvc.perform(post("/api/v1/checkout/preview")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "shippingAddressId", addressId,
                                "promoCode", "vip20"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.appliedPromoCode").value("VIP20"))
                .andExpect(jsonPath("$.payload.discountAmount").value(24.00))
                .andExpect(jsonPath("$.payload.totalAmount").value(96.00));

        // Place order consumes per-user quota (1)
        MvcResult orderRes = mockMvc.perform(post("/api/v1/checkout/place-order")
                        .header("Authorization", "Bearer " + customerToken)
                        .header("Idempotency-Key", "promo-order-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "shippingAddressId", addressId,
                                "promoCode", "VIP20"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.appliedPromoCode").value("VIP20"))
                .andExpect(jsonPath("$.payload.discountAmount").value(24.00))
                .andExpect(jsonPath("$.payload.totalAmount").value(96.00))
                .andReturn();
        String orderId = objectMapper.readTree(orderRes.getResponse().getContentAsString())
                .get("payload").get("orderId").asString();

        // Second validate now blocked due to maxUsagePerUser=1
        mockMvc.perform(post("/api/v1/promotions/validate")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "code", "VIP20",
                                "subtotal", new BigDecimal("120.00")
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.valid").value(false));

        // Cancel unpaid order releases coupon usage so customer can validate & reuse it
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/cancel")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("CANCELLED"));

        mockMvc.perform(post("/api/v1/promotions/validate")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "code", "VIP20",
                                "subtotal", new BigDecimal("120.00")
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.valid").value(true));
    }

    @Test
    void cmsBannersAndStoreSettingsPropagateToPublicStorefrontAndCheckout() throws Exception {
        UUID customerId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        String customerToken = "cms-customer";
        String adminToken = "cms-admin";

        stubJwt(customerToken, customerId, "cms-customer@example.com");
        stubJwt(adminToken, adminId, "cms-admin@example.com");
        insertUser(customerId, "cms-customer@example.com", "CMS Shopper", "ROLE_CUSTOMER");
        insertUser(adminId, "cms-admin@example.com", "CMS Admin", "ROLE_ADMIN");

        // Customer cannot mutate admin CMS banners or settings
        String banner1Json = objectMapper.writeValueAsString(Map.of(
                "title", "Autumn Collection",
                "subtitle", "Cashmere & Wool",
                "imageUrl", "https://cdn.example.com/banners/autumn.jpg",
                "linkType", "CATEGORY",
                "linkTarget", "coats",
                "displayOrder", 1,
                "isActive", true,
                "startsAt", Instant.now().minusSeconds(300).toString(),
                "expiresAt", Instant.now().plusSeconds(3600).toString()
        ));

        mockMvc.perform(post("/api/v1/admin/banners")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(banner1Json))
                .andExpect(status().isForbidden());

        MvcResult b1Res = mockMvc.perform(post("/api/v1/admin/banners")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(banner1Json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.title").value("Autumn Collection"))
                .andReturn();
        String banner1Id = objectMapper.readTree(b1Res.getResponse().getContentAsString())
                .get("payload").get("id").asString();

        // Create an expired banner + another active banner; public endpoint returns only visible active ones
        String expiredBannerJson = objectMapper.writeValueAsString(Map.of(
                "title", "Expired Flash Sale",
                "imageUrl", "https://cdn.example.com/banners/expired.jpg",
                "displayOrder", 0,
                "isActive", true,
                "startsAt", Instant.now().minusSeconds(7200).toString(),
                "expiresAt", Instant.now().minusSeconds(60).toString()
        ));
        mockMvc.perform(post("/api/v1/admin/banners")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(expiredBannerJson))
                .andExpect(status().isCreated());

        String banner2Json = objectMapper.writeValueAsString(Map.of(
                "title", "New Arrivals",
                "imageUrl", "https://cdn.example.com/banners/new.jpg",
                "displayOrder", 0,
                "isActive", true
        ));
        MvcResult b2Res = mockMvc.perform(post("/api/v1/admin/banners")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(banner2Json))
                .andExpect(status().isCreated())
                .andReturn();
        String banner2Id = objectMapper.readTree(b2Res.getResponse().getContentAsString())
                .get("payload").get("id").asString();

        // Reorder so banner1 comes first
        mockMvc.perform(patch("/api/v1/admin/banners/reorder")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("orderedIds", java.util.List.of(banner1Id, banner2Id)))))
                .andExpect(status().isNoContent());

        // Public storefront endpoint works without Authorization header and omits expired banner
        mockMvc.perform(get("/api/v1/storefront/banners"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.length()").value(2))
                .andExpect(jsonPath("$.payload[0].title").value("Autumn Collection"))
                .andExpect(jsonPath("$.payload[1].title").value("New Arrivals"));

        // Admin updates store settings & exchange rate; public storefront & checkout preview reflect new KHR rate
        mockMvc.perform(get("/api/v1/admin/settings")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        String settingsUpdate = objectMapper.writeValueAsString(Map.of(
                "storeName", "MA Flagship Boutique",
                "supportEmail", "concierge@ma-atelier.com",
                "supportPhone", "+855 23 888 999",
                "currency", "USD",
                "exchangeRateKhr", new BigDecimal("4050.00"),
                "vatNumber", "VAT-2026-001",
                "autoAssignCouriers", true
        ));
        mockMvc.perform(put("/api/v1/admin/settings")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(settingsUpdate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.storeName").value("MA Flagship Boutique"))
                .andExpect(jsonPath("$.payload.exchangeRateKhr").value(4050.00));

        mockMvc.perform(get("/api/v1/storefront/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.storeName").value("MA Flagship Boutique"))
                .andExpect(jsonPath("$.payload.exchangeRateKhr").value(4050.00))
                .andExpect(jsonPath("$.payload.standardShippingFee").value(2.50))
                .andExpect(jsonPath("$.payload.freeShippingThreshold").value(100.00))
                .andExpect(jsonPath("$.payload.estimatedShipBusinessDays").value(2))
                .andExpect(jsonPath("$.payload.refundWindowDays").value(7))
                .andExpect(jsonPath("$.payload.refundPolicySummary").isNotEmpty());

        MvcResult addrRes = mockMvc.perform(post("/api/v1/address")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "label", "Work",
                                "recipientName", "CMS Shopper",
                                "phone", "+85512000222",
                                "street", "Norodom Blvd",
                                "city", "Phnom Penh",
                                "country", "Cambodia",
                                "isDefault", true
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String addressId = objectMapper.readTree(addrRes.getResponse().getContentAsString())
                .get("payload").get("id").asString();

        MvcResult cartAddRes = mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "variantId", variantAId.toString(),
                                "quantity", 1
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.items[0].originalPrice").value(150.00))
                .andExpect(jsonPath("$.payload.estimatedShippingFee").value(0.00))
                .andExpect(jsonPath("$.payload.freeShippingThreshold").value(100.00))
                .andExpect(jsonPath("$.payload.estimatedTotal").value(120.00))
                .andReturn();
        String cartItemId = objectMapper.readTree(cartAddRes.getResponse().getContentAsString())
                .get("payload").get("items").get(0).get("id").asString();

        // Select-all toggles cart selection atomically
        mockMvc.perform(patch("/api/v1/cart/select-all")
                        .param("selected", "false")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.selectedQuantity").value(0))
                .andExpect(jsonPath("$.payload.estimatedSubtotal").value(0.00))
                .andExpect(jsonPath("$.payload.estimatedShippingFee").value(0.00))
                .andExpect(jsonPath("$.payload.estimatedTotal").value(0.00));

        mockMvc.perform(patch("/api/v1/cart/select-all")
                        .param("selected", "true")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.selectedQuantity").value(1))
                .andExpect(jsonPath("$.payload.estimatedSubtotal").value(120.00))
                .andExpect(jsonPath("$.payload.estimatedShippingFee").value(0.00))
                .andExpect(jsonPath("$.payload.estimatedTotal").value(120.00));

        mockMvc.perform(post("/api/v1/checkout/preview")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("shippingAddressId", addressId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.exchangeRate").value(4050.00))
                .andExpect(jsonPath("$.payload.estimatedShipDate").isNotEmpty())
                .andExpect(jsonPath("$.payload.refundWindowDays").value(7));

        // Atomic move-to-wishlist removes cart row and adds product to customer's wishlist
        mockMvc.perform(post("/api/v1/cart/items/{cartItemId}/move-to-wishlist", cartItemId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.totalLineItems").value(0))
                .andExpect(jsonPath("$.payload.estimatedTotal").value(0.00));

        mockMvc.perform(get("/api/v1/wishlist")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload[0].productId").value(productAId));
    }

    @Test
    void adminSalesAnalyticsAndTopProductsExcludeUnpaidCancelledAndEnforceRoleAndTimezone() throws Exception {
        UUID customerId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        String customerToken = "analytics-customer";
        String adminToken = "analytics-admin";

        stubJwt(customerToken, customerId, "a-cust@example.com");
        stubJwt(adminToken, adminId, "a-admin@example.com");
        insertUser(customerId, "a-cust@example.com", "Analytics Shopper", "ROLE_CUSTOMER");
        insertUser(adminId, "a-admin@example.com", "Analytics Admin", "ROLE_ADMIN");

        // 2026-12-10 00:30 UTC+7 (= 2026-12-09T17:30:00Z): PAID $120
        insertOrderWithItem(customerId, "AN-PAID-1", "PAID", new BigDecimal("120.00"),
                Instant.parse("2026-12-09T17:30:00Z"));
        // 2026-12-10 20:00 UTC+7 (= 2026-12-10T13:00:00Z): PAYMENT_PENDING $99 (excluded from revenue)
        insertOrderWithItem(customerId, "AN-PEND-1", "PAYMENT_PENDING", new BigDecimal("99.00"),
                Instant.parse("2026-12-10T13:00:00Z"));
        // 2026-12-10 21:00 UTC+7 (= 2026-12-10T14:00:00Z): CANCELLED $75 (excluded from revenue)
        insertOrderWithItem(customerId, "AN-CANC-1", "CANCELLED", new BigDecimal("75.00"),
                Instant.parse("2026-12-10T14:00:00Z"));

        mockMvc.perform(get("/api/v1/admin/dashboard/analytics")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/dashboard/analytics")
                        .param("from", "2026-12-10")
                        .param("to", "2026-12-10")
                        .param("timezone", "Asia/Phnom_Penh")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.grossSales").value(120.00))
                .andExpect(jsonPath("$.payload.netSales").value(120.00))
                .andExpect(jsonPath("$.payload.totalOrders").value(3))
                .andExpect(jsonPath("$.payload.paidOrders").value(1))
                .andExpect(jsonPath("$.payload.cancelledOrders").value(1))
                .andExpect(jsonPath("$.payload.averageOrderValue").value(120.00))
                .andExpect(jsonPath("$.payload.dailySales[0].date").value("2026-12-10"))
                .andExpect(jsonPath("$.payload.dailySales[0].paidOrderCount").value(1));

        mockMvc.perform(get("/api/v1/admin/dashboard/top-products")
                        .param("from", "2026-12-10")
                        .param("to", "2026-12-10")
                        .param("timezone", "Asia/Phnom_Penh")
                        .param("limit", "5")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.length()").value(1))
                .andExpect(jsonPath("$.payload[0].productId").value(productAId))
                .andExpect(jsonPath("$.payload[0].unitsSold").value(1))
                .andExpect(jsonPath("$.payload[0].grossRevenue").value(120.00));
    }

    @Test
    void adminTaxonomyTreeNestsCategoriesAndRejectsCustomers() throws Exception {
        UUID customerId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        stubJwt("tree-customer", customerId, "tree-customer@example.com");
        stubJwt("tree-admin", adminId, "tree-admin@example.com");
        insertUser(customerId, "tree-customer@example.com", "Tree Customer", "ROLE_CUSTOMER");
        insertUser(adminId, "tree-admin@example.com", "Tree Admin", "ROLE_ADMIN");
        jdbcTemplate.update(
                "INSERT INTO departments (id, slug, name, display_order) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), "men", "Men", 2
        );

        mockMvc.perform(get("/api/v1/admin/taxonomy/tree")
                        .header("Authorization", "Bearer tree-customer"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/taxonomy/tree")
                        .header("Authorization", "Bearer tree-admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.length()").value(2))
                .andExpect(jsonPath("$.payload[0].slug").value("women"))
                .andExpect(jsonPath("$.payload[0].categories[0].slug").value("outerwear"))
                .andExpect(jsonPath("$.payload[0].categories[0].subcategories[0].slug").value("coats"))
                .andExpect(jsonPath("$.payload[1].slug").value("men"))
                .andExpect(jsonPath("$.payload[1].categories.length()").value(0));
    }

    @Test
    void adminUsersFilterByAuthProviderMatchesPrimaryAndLinkedGoogleUsers() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID emailOnlyId = UUID.randomUUID();
        UUID googleOnlyId = UUID.randomUUID();
        UUID linkedId = UUID.randomUUID();
        String adminToken = "auth-filter-admin-token";

        stubJwt(adminToken, adminId, "admin.filter@example.com");
        insertUserWithProviders(adminId, "admin.filter@example.com", "Filter Admin", "ROLE_ADMIN", "EMAIL", "EMAIL");
        insertUserWithProviders(emailOnlyId, "email.only@example.com", "Email Shopper", "ROLE_CUSTOMER", "EMAIL", "EMAIL");
        insertUserWithProviders(googleOnlyId, "google.only@gmail.com", "Google Shopper", "ROLE_CUSTOMER", "GOOGLE", "GOOGLE");
        insertUserWithProviders(linkedId, "linked@gmail.com", "Linked Shopper", "ROLE_CUSTOMER", "EMAIL", "EMAIL,GOOGLE");

        MvcResult googleFilterResult = mockMvc.perform(get("/api/v1/admin/users")
                        .param("authProvider", "GOOGLE")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andReturn();

        JsonNode googlePayload = objectMapper.readTree(googleFilterResult.getResponse().getContentAsString()).path("payload");
        Set<String> googleIds = new HashSet<>();
        Map<String, JsonNode> googleUsersById = new HashMap<>();
        for (JsonNode userNode : googlePayload) {
            String id = userNode.path("id").asString();
            googleIds.add(id);
            googleUsersById.put(id, userNode);
        }
        assertTrue(googleIds.contains(googleOnlyId.toString()));
        assertTrue(googleIds.contains(linkedId.toString()));
        assertFalse(googleIds.contains(emailOnlyId.toString()));
        assertFalse(googleIds.contains(adminId.toString()));

        assertEquals("GOOGLE", googleUsersById.get(googleOnlyId.toString()).path("authProvider").asString());
        Set<String> linkedProviderTokens = new HashSet<>();
        for (JsonNode providerNode : googleUsersById.get(linkedId.toString()).path("linkedProviders")) {
            linkedProviderTokens.add(providerNode.asString());
        }
        assertTrue(linkedProviderTokens.contains("EMAIL"));
        assertTrue(linkedProviderTokens.contains("GOOGLE"));

        MvcResult emailFilterResult = mockMvc.perform(get("/api/v1/admin/users")
                        .param("authProvider", "EMAIL")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andReturn();

        JsonNode emailPayload = objectMapper.readTree(emailFilterResult.getResponse().getContentAsString()).path("payload");
        Set<String> emailIds = new HashSet<>();
        for (JsonNode userNode : emailPayload) {
            emailIds.add(userNode.path("id").asString());
        }
        assertTrue(emailIds.contains(adminId.toString()));
        assertTrue(emailIds.contains(emailOnlyId.toString()));
        assertTrue(emailIds.contains(linkedId.toString()));
        assertFalse(emailIds.contains(googleOnlyId.toString()));
    }

    private void stubJwt(String tokenValue, UUID userId, String email) {
        Jwt jwt = Jwt.withTokenValue(tokenValue)
                .header("alg", "ES256")
                .subject(userId.toString())
                .claim("email", email)
                .issuedAt(Instant.now().minusSeconds(60))
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        when(jwtDecoder.decode(tokenValue)).thenReturn(jwt);
    }

    private void insertUser(UUID id, String email, String fullName, String role) {
        jdbcTemplate.update(
                "INSERT INTO users (id, email, full_name, role, is_active) VALUES (?, ?, ?, ?, ?)",
                id, email, fullName, role, true
        );
    }

    private void insertUserWithProviders(
            UUID id,
            String email,
            String fullName,
            String role,
            String authProvider,
            String linkedProviders
    ) {
        jdbcTemplate.update(
                "INSERT INTO users (id, email, full_name, role, auth_provider, linked_providers, is_active) VALUES (?, ?, ?, ?, ?, ?, ?)",
                id, email, fullName, role, authProvider, linkedProviders, true
        );
    }

    private UUID insertOrderWithItem(UUID customerId, String orderNumber, String status, BigDecimal total, Instant createdAt) {
        UUID orderId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO orders (id, order_number, customer_id, status, subtotal, shipping_fee, discount_amount, total_amount,
                                    recipient_name, recipient_phone, shipping_street, shipping_city, shipping_country, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                orderId, orderNumber, customerId, status,
                total, BigDecimal.ZERO, BigDecimal.ZERO, total,
                "Dara Buyer", "+85512345678", "St 271", "Phnom Penh", "Cambodia", createdAt, createdAt
        );
        jdbcTemplate.update("""
                INSERT INTO order_items (id, order_id, product_id, variant_id, snapshot_title, snapshot_brand,
                                         snapshot_color, snapshot_size, snapshot_unit_price, quantity)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(), orderId, productAId, variantAId, "Cashmere Coat", "MA Atelier",
                "Noir", "M", total, 1
        );
        return orderId;
    }
}
