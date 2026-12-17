# Flutter Mobile Integration Readiness Implementation Plan

> **For Claude:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Complete the final backend mobile-readiness polish (normal shipping fee policy + auto-calculated estimated ship date + refund policy visibility + atomic move-to-wishlist), standalone idempotent dev seed dataset, and screen-by-endpoint Mobile API Integration Guide so `sengtri457/Ecormmerce_MA` (`main` @ `0674b9c`) connects cleanly to `ecommerce-MA-backend` (`development` @ `d745a06`) across Auth -> Browse -> Wishlist -> Bag -> Promo -> Checkout -> Bakong KHQR Payment Successful -> Estimated Ship Date & Refund Policy / Refund Request (with zero live delivery tracking).

**Architecture:** Zero Flyway schema changes (`V1`–`V1_9` untouched). Centralize shipping fee (`\$2.50`, free `>= \$100.00`) and estimated ship-date calculation (`+2` business days Mon–Fri in `Asia/Phnom_Penh`) in `ShippingPolicyProperties` (`app.shipping.*`), reuse `RefundProperties` (`app.refund.window-days=7`) for refund policy exposure across `cms` and `order`, add atomic `POST /api/v1/cart/items/{cartItemId}/move-to-wishlist` delegating `cart -> wishlist`, provide a standalone idempotent dev seed under `backend/scripts/`, and document the complete mobile contract in `docs/FLUTTER_MOBILE_INTEGRATION_GUIDE.md`.

**Tech Stack:** Java 21, Spring Boot 4.1.2, Spring Data JPA / Hibernate 7.4, JUnit 5 + MockMvc, H2 (`test` profile), PostgreSQL 16 + PostGIS 3.4 (Docker & CI).

---

## Brainstorming Record

### Understanding Summary
- **What is being built:** A targeted backend mobile-readiness polish (`ShippingPolicyProperties` for normal shipping fee + Mon–Fri business-day `estimatedShipDate`, `RefundProperties` policy visibility on storefront settings and order responses, `CartResponse` shipping estimate, and atomic `POST /api/v1/cart/items/{cartItemId}/move-to-wishlist`), paired with a standalone idempotent dev seed dataset (`backend/scripts/seed-dev-catalog.{sql,ps1}`) and a comprehensive `docs/FLUTTER_MOBILE_INTEGRATION_GUIDE.md`.
- **Why it exists:** Normal shipping fee calculation stays active across Bag and Checkout, while the post-payment mobile experience ends cleanly at **Payment Successful (`PAID`) -> Estimated Ship Date -> Refund Policy / Refund Request** with no live delivery or courier location tracking.
- **Who it is for:** Mobile shoppers (guest catalog browsing + authenticated Supabase customers) and the Flutter mobile developer(s) wiring `Ecormmerce_MA`.
- **Key constraints:** Stay on the `development` branch workflow (`feat/flutter-mobile-integration-readiness` -> PR into `development`), keep Flyway migrations `V1`–`V1_9` untouched, follow Spring Boot 4.1.2 / Java 21 modular monolith conventions, and include the `AGENTS.md` `Co-Authored-By` trailer on every commit.
- **Explicit non-goals:** No delivery/courier integration or live tracking (`delivery_tracking_logs` unused by mobile, no courier GPS/location map UI), no payment webhooks, no saved credit cards, no push notifications service, and no per-department/placement CMS banner schema changes (`home_banners` stays global).

### Assumptions (Non-Functional Defaults)
- **Authentication & Security:** Mobile integration uses Supabase Auth (`supabase-jwt` ES256) with automatic first-login user provisioning in `UserProvisioningServiceImpl`; `dev-basic` remains strictly for local developer/Swagger testing.
- **Currency & Pricing:** Server calculations are authoritative in `USD` (with KHR conversion via `store_settings.exchange_rate_khr`); standard shipping fee is `\$2.50` and free shipping applies at subtotal `>= \$100.00`.
- **Ship Date & Refund Policy:** `estimatedShipDate` is calculated as `+2` business days (Monday–Friday) in `Asia/Phnom_Penh` timezone; customer refund window defaults to `7` days from confirmed payment (`RefundProperties`).
- **Scale & Performance:** Catalog queries use standard Spring `Pageable` pagination (`size=20`); responses avoid N+1 client round trips via additive fields and atomic endpoints.
- **Reliability & Compatibility:** Checkout enforces `Idempotency-Key`; Bakong KHQR payment verification obeys the 3-second backend cooldown; all DTO updates are strictly additive and backward-compatible.

### Decision Log

| # | Decision | Alternatives Considered | Rationale |
|---|---|---|---|
| **D1** | Keep Flutter department lookbooks/promo styling static; use backend `home_banners` for global Hero Carousel | Extend `home_banners` with `departmentId`/`placement` via `V1_10` | YAGNI — avoids schema and admin UI overhead before mobile v1 connects. |
| **D2** | Centralize normal shipping fee (`\$2.50` / free `>= \$100.00`) and estimated ship-date business-day rule (`+2` Mon–Fri business days, `Asia/Phnom_Penh`) in `ShippingPolicyProperties` (`app.shipping.*`) with zero DB migration | Add `store_settings` DB columns via `V1_10` or calendar-day calculation | Single source of truth across `order`, `cart`, and `cms` with clean business-day semantics and zero migration risk. |
| **D3** | End customer post-payment flow at Payment Successful (`PAID`) + `estimatedShipDate` + Refund Policy (`refundWindowDays`, `refundPolicySummary`, `refundEligibleUntil`) | Expose courier/live delivery tracking endpoints and map UI | Matches user scope: ship date visibility and refund policy without live delivery location tracking. |
| **D4** | Delegate `CartServiceImpl.moveItemToWishlist` to `WishlistService` inside one `@Transactional` boundary | Two sequential client calls or direct `WishlistRepository` injection into `cart` | Atomic 1-request UX while keeping module dependencies explicit (`cart -> wishlist`). |
| **D5** | Deliver dev seed as standalone SQL + PowerShell scripts under `backend/scripts/` | Flyway migration or Spring `@Profile("local")` `CommandLineRunner` | Keeps production migrations and `src/main/java` clean; runnable against local Docker Postgres or dev Supabase DB. |

### Key Risks & Guardrails
- `ApiContractDocumentationTest` strictly checks that every controller endpoint matches `docs/API_CONTRACT_AND_DATABASE_SCHEMA.md` (`| \`POST\` | \`/api/v1/cart/items/{cartItemId}/move-to-wishlist\` | Customer | ... | Implemented |`). Keep the doc updated in lockstep.
- Never edit or delete applied Flyway migrations `V1`–`V1_9`.
- Never commit `.env`, credentials, `.agents/`, or untracked `AGENTS.md`.
- Base all implementation commits on a feature branch created from `development` (`feat/flutter-mobile-integration-readiness`), target PRs at `development` only, and include `Co-Authored-By: DeepSeek V4.1 Flash 1214 Free <noreply@opencode.ai>`.

---

## Implementation Tasks

### Task 1: Shared `ShippingPolicyProperties` (Fee + Business-Day Ship Date) & Refund Policy Exposure

**Files:**
- Create: `backend/src/main/java/com/ma/backend/config/ShippingPolicyProperties.java`
- Create: `backend/src/test/java/com/ma/backend/config/ShippingPolicyPropertiesTest.java`
- Modify: `backend/src/main/resources/application.properties`
- Modify: `backend/src/main/resources/application-supabase.properties`
- Modify: `backend/src/main/java/com/ma/backend/modules/payment/config/RefundProperties.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/cms/dto/response/PublicStoreSettingsResponse.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/cms/service/impl/StoreSettingsServiceImpl.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/order/dto/response/CheckoutPreviewResponse.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/order/dto/response/CheckoutOrderResponse.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/order/dto/response/OrderSummaryResponse.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/order/dto/response/OrderDetailResponse.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/order/service/impl/CheckoutServiceImpl.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/order/service/impl/OrderServiceImpl.java`
- Modify: `backend/src/test/java/com/ma/backend/modules/cms/service/impl/StoreSettingsServiceImplTest.java`
- Modify: `backend/src/test/java/com/ma/backend/modules/order/service/impl/CheckoutServiceImplTest.java`
- Modify: `backend/src/test/java/com/ma/backend/modules/order/service/impl/OrderServiceImplTest.java`

**Implementation:**
1. Create `ShippingPolicyProperties` in `com.ma.backend.config` annotated with `@Component`, `@Getter`, `@Setter`, `@ConfigurationProperties(prefix = "app.shipping")` (`BackendApplication` does not use `@ConfigurationPropertiesScan`, so `@Component` ensures Spring bean registration while allowing direct `new ShippingPolicyProperties()` in unit tests):
   - Constants: `DEFAULT_STANDARD_FEE = new BigDecimal("2.50")`, `DEFAULT_FREE_THRESHOLD = new BigDecimal("100.00")`, `DEFAULT_ESTIMATED_SHIP_BUSINESS_DAYS = 2`, `DEFAULT_TIMEZONE = "Asia/Phnom_Penh"`.
   - Fields: `standardFee = DEFAULT_STANDARD_FEE`, `freeThreshold = DEFAULT_FREE_THRESHOLD`, `estimatedShipBusinessDays = DEFAULT_ESTIMATED_SHIP_BUSINESS_DAYS`, `timezone = DEFAULT_TIMEZONE`.
   - `resolvedStandardFee()`: returns `standardFee` scaled to 2 decimal places (`RoundingMode.HALF_UP`) if non-null and `>= 0`, else `DEFAULT_STANDARD_FEE`.
   - `resolvedFreeThreshold()`: returns `freeThreshold` scaled to 2 decimal places (`RoundingMode.HALF_UP`) if non-null and `>= 0`, else `DEFAULT_FREE_THRESHOLD`.
   - `resolvedEstimatedShipBusinessDays()`: returns `estimatedShipBusinessDays > 0 ? estimatedShipBusinessDays : DEFAULT_ESTIMATED_SHIP_BUSINESS_DAYS`.
   - `resolvedZoneId()`: resolves `ZoneId.of(timezone)` when non-blank and valid, else falls back to `ZoneId.of(DEFAULT_TIMEZONE)`.
   - `calculateShippingFee(BigDecimal subtotal)`: returns `0.00` (`BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)`) when `subtotal == null || subtotal.compareTo(BigDecimal.ZERO) <= 0 || subtotal.compareTo(resolvedFreeThreshold()) >= 0`; otherwise returns `resolvedStandardFee()`.
   - `calculateEstimatedShipDate(Instant referenceTime)`: converts `referenceTime` (or `Instant.now()` if null) to `LocalDate` in `resolvedZoneId()` (`Asia/Phnom_Penh`), then steps forward day-by-day counting only Monday–Friday until `resolvedEstimatedShipBusinessDays()` business days are added.
2. Add externalized shipping defaults to both `backend/src/main/resources/application.properties` and `backend/src/main/resources/application-supabase.properties`:
   - `app.shipping.standard-fee=${APP_SHIPPING_STANDARD_FEE:2.50}`
   - `app.shipping.free-threshold=${APP_SHIPPING_FREE_THRESHOLD:100.00}`
   - `app.shipping.estimated-ship-business-days=${APP_SHIPPING_ESTIMATED_SHIP_BUSINESS_DAYS:2}`
   - `app.shipping.timezone=${APP_SHIPPING_TIMEZONE:Asia/Phnom_Penh}`
3. Update `RefundProperties`:
   - Add `resolvedWindowDays()` returning `windowDays > 0 ? windowDays : 7`.
   - Add `refundPolicySummary()` returning `"Orders are eligible for a refund request within " + resolvedWindowDays() + " days of payment confirmation."`.
   - Delegate `windowDuration()` to `Duration.ofDays(resolvedWindowDays())`.
4. Update `PublicStoreSettingsResponse` and `StoreSettingsServiceImpl`:
   - Add additive fields: `standardShippingFee`, `freeShippingThreshold`, `estimatedShipBusinessDays`, `refundWindowDays`, `refundPolicySummary`.
   - Inject `ShippingPolicyProperties` and `RefundProperties` into `StoreSettingsServiceImpl` and populate all 5 fields in `getPublicSettings()`.
5. Update `CheckoutPreviewResponse`, `CheckoutOrderResponse`, and `CheckoutServiceImpl`:
   - Add `LocalDate estimatedShipDate` and `Integer refundWindowDays` to both DTOs.
   - Inject `ShippingPolicyProperties` and `RefundProperties` into `CheckoutServiceImpl` (keep `FREE_SHIPPING_THRESHOLD` and `STANDARD_SHIPPING_FEE` public constants unchanged for compatibility).
   - Delegate shipping fee to `shippingPolicyProperties.calculateShippingFee(subtotal)`.
   - Populate `estimatedShipDate` via `shippingPolicyProperties.calculateEstimatedShipDate(Instant.now())` (preview) and `shippingPolicyProperties.calculateEstimatedShipDate(saved.getCreatedAt())` (place-order), and `refundWindowDays` via `refundProperties.resolvedWindowDays()`.
6. Update `OrderSummaryResponse`, `OrderDetailResponse`, and `OrderServiceImpl`:
   - Add `LocalDate estimatedShipDate` to `OrderSummaryResponse` and `OrderDetailResponse`; add `Integer refundWindowDays` and `Instant refundEligibleUntil` to `OrderDetailResponse`.
   - Inject `ShippingPolicyProperties` and `RefundProperties` into `OrderServiceImpl`.
   - In `toSummaryResponse(Order order)`: compute `estimatedShipDate = isShipDateApplicable(order.getStatus()) ? shippingPolicyProperties.calculateEstimatedShipDate(order.getCreatedAt()) : null` (applicable when status is NOT `CANCELLED` and NOT `REFUNDED`).
   - In `toDetailResponse(Order order)`: resolve `paidAt` from already-fetched `history` (`OrderStatus.PAID` entry `changedAt`, falling back to `order.getCreatedAt()`) with zero extra DB queries, then compute:
     - `estimatedShipDate`: `isShipDateApplicable(order.getStatus()) ? shippingPolicyProperties.calculateEstimatedShipDate(paidAt) : null`.
     - `refundWindowDays`: `refundProperties.resolvedWindowDays()`.
     - `refundEligibleUntil`: when `order.getStatus()` is in `{PAID, PROCESSING, READY_FOR_PICKUP, DELIVERED}` and `paidAt != null`, compute `paidAt.plus(refundProperties.windowDuration())`; otherwise `null`.
7. Write and update unit tests:
   - `ShippingPolicyPropertiesTest`: verify shipping fee boundaries (`null`, `0.00`, negative, `99.99`, `100.00`, `150.00`, custom configured values) AND business-day ship-date calculation (Wed -> Fri, Thu -> Mon skipping Sat/Sun, Fri -> Tue, Sat -> Tue, Sun -> Tue, plus `Asia/Phnom_Penh` timezone cutoff boundary).
   - `StoreSettingsServiceImplTest`, `CheckoutServiceImplTest`, and `OrderServiceImplTest`: update constructors (`new ShippingPolicyProperties()`, `new RefundProperties()`) and assert `estimatedShipDate`, `refundWindowDays`, `refundPolicySummary`, and `refundEligibleUntil` (including `null` on `PAYMENT_PENDING`, `CANCELLED`, and `REFUNDED`).

**Verify:**
```powershell
.\mvnw.cmd test -Dtest=ShippingPolicyPropertiesTest,StoreSettingsServiceImplTest,CheckoutServiceImplTest,OrderServiceImplTest
```

---

### Task 2: Bag Shipping Estimate on `CartResponse` & Atomic `POST /api/v1/cart/items/{cartItemId}/move-to-wishlist`

**Files:**
- Modify: `backend/src/main/java/com/ma/backend/modules/cart/dto/response/CartResponse.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/cart/service/CartService.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/cart/service/impl/CartServiceImpl.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/cart/controller/CartController.java`
- Modify: `backend/src/test/java/com/ma/backend/modules/cart/service/impl/CartServiceImplTest.java`
- Modify: `backend/src/test/java/com/ma/backend/modules/cart/controller/CartControllerTest.java`

**Implementation:**
1. Extend `CartResponse` with three additive fields:
   - `private BigDecimal estimatedShippingFee;`
   - `private BigDecimal freeShippingThreshold;`
   - `private BigDecimal estimatedTotal;`
2. Add `CartResponse moveItemToWishlist(UUID cartItemId);` to `CartService`.
3. Update `CartServiceImpl`:
   - Inject `private final WishlistService wishlistService;` and `private final ShippingPolicyProperties shippingPolicyProperties;`.
   - In `buildCartResponse(UUID userId)`:
     - `BigDecimal estimatedShippingFee = shippingPolicyProperties.calculateShippingFee(estimatedSubtotal);`
     - `BigDecimal freeShippingThreshold = shippingPolicyProperties.resolvedFreeThreshold();`
     - `BigDecimal estimatedTotal = estimatedSubtotal.add(estimatedShippingFee).setScale(2, RoundingMode.HALF_UP);`
     - When cart is empty or all items are unselected/unavailable, `estimatedSubtotal` is `0.00`, so both `estimatedShippingFee` and `estimatedTotal` cleanly resolve to `0.00`.
   - Implement `@Transactional public CartResponse moveItemToWishlist(UUID cartItemId)`:
     - `UUID userId = currentUserService.getUserId();`
     - `lockActiveUser(userId);`
     - Load `CartItem item = cartItemRepository.findByIdAndUserId(cartItemId, userId).orElseThrow(() -> new ResourceNotFoundException("Cart item not found."));`
     - Guard against null variant or product (`throw new ResourceNotFoundException("Product not found.");`).
     - Extract `Integer productId = item.getVariant().getProduct().getId();`.
     - Call `wishlistService.addToWishlist(productId);` inside the same transaction (validates product is active & not soft-deleted, idempotent if already wishlisted, rolls back if unavailable so the cart item is never silently lost).
     - Delete `cartItemRepository.delete(item);` and return `buildCartResponse(userId)`.
4. Update `CartController`:
   - Add `@PostMapping("/items/{cartItemId}/move-to-wishlist")` with OpenAPI `@Operation(summary = "Move a cart item to the customer's wishlist")` returning `ResponseEntity.ok(ApiResponseUtil.success("Cart item moved to wishlist successfully", cartService.moveItemToWishlist(cartItemId)))`.
5. Update unit and MockMvc tests:
   - `CartServiceImplTest`: update `setUp()` to inject `@Mock WishlistService` and `new ShippingPolicyProperties()`; test (a) `estimatedShippingFee` = `2.50` when `0 < estimatedSubtotal < 100.00`, `0.00` when `>= 100.00`, `0.00` when cart is empty/unselected; (b) `moveItemToWishlist` calls `wishlistService.addToWishlist(productId)`, deletes the cart item, and returns the updated cart; (c) missing/unowned cart item throws `ResourceNotFoundException` (`404`) without calling `wishlistService`; (d) `moveItemToWishlist` does not call `cartItemRepository.delete(...)` when `wishlistService.addToWishlist` throws `ResourceNotFoundException`.
   - `CartControllerTest`: assert `estimatedShippingFee`, `freeShippingThreshold`, and `estimatedTotal` on `GET /api/v1/cart`; test `POST /api/v1/cart/items/{cartItemId}/move-to-wishlist` returning `200 OK` and `404 Not Found`.

**Verify:**
```powershell
.\mvnw.cmd test -Dtest=CartServiceImplTest,CartControllerTest
```

---

### Task 3: API Contract Doc Sync & HTTP E2E Integration Verification

**Files:**
- Modify: `docs/API_CONTRACT_AND_DATABASE_SCHEMA.md`
- Modify: `backend/src/test/java/com/ma/backend/e2e/StorefrontAndAdminJourneyIntegrationTest.java`
- Modify (if needed for paid/refund assertions): `backend/src/test/java/com/ma/backend/e2e/CustomerEcommerceJourneyIntegrationTest.java`

**Implementation:**
1. Update `docs/API_CONTRACT_AND_DATABASE_SCHEMA.md`:
   - Add the new implemented row under Cart endpoints:
     `| \`POST\` | \`/api/v1/cart/items/{cartItemId}/move-to-wishlist\` | Customer | Atomically add cart item's product to wishlist and remove it from cart | Implemented |`
   - Document the additive fields across:
     - `CartResponse`: `estimatedShippingFee`, `freeShippingThreshold`, `estimatedTotal`.
     - `PublicStoreSettingsResponse`: `standardShippingFee`, `freeShippingThreshold`, `estimatedShipBusinessDays`, `refundWindowDays`, `refundPolicySummary`.
     - `CheckoutPreviewResponse` & `CheckoutOrderResponse`: `estimatedShipDate`, `refundWindowDays`.
     - `OrderSummaryResponse`: `estimatedShipDate`.
     - `OrderDetailResponse`: `estimatedShipDate`, `refundWindowDays`, `refundEligibleUntil`.
2. Update E2E tests (`StorefrontAndAdminJourneyIntegrationTest` / `CustomerEcommerceJourneyIntegrationTest`):
   - Assert `$.payload.standardShippingFee` (`2.50`), `$.payload.freeShippingThreshold` (`100.00`), `$.payload.estimatedShipBusinessDays` (`2`), `$.payload.refundWindowDays` (`7`), and `$.payload.refundPolicySummary` on `GET /api/v1/storefront/settings`.
   - Assert `$.payload.estimatedShippingFee`, `$.payload.freeShippingThreshold`, and `$.payload.estimatedTotal` on cart responses (including `0.00` when unselected via `PATCH /api/v1/cart/select-all?selected=false`).
   - Exercise `POST /api/v1/cart/items/{cartItemId}/move-to-wishlist` end-to-end and verify cart becomes empty while the product appears in `GET /api/v1/wishlist`.
   - Assert `estimatedShipDate` (ISO `YYYY-MM-DD`) and `refundWindowDays` / `refundEligibleUntil` across checkout preview, placed order, and paid order detail (and verify `estimatedShipDate` / `refundEligibleUntil` are `null` on cancelled or refunded orders).

**Verify:**
```powershell
.\mvnw.cmd test -Dtest=ApiContractDocumentationTest,StorefrontAndAdminJourneyIntegrationTest,CustomerEcommerceJourneyIntegrationTest
```

---

### Task 4: Standalone Idempotent Dev Seed Dataset (`backend/scripts/seed-dev-catalog.sql` + `seed-dev-catalog.ps1`)

**Files:**
- Create: `backend/scripts/seed-dev-catalog.sql`
- Create: `backend/scripts/seed-dev-catalog.ps1`

**Implementation:**
1. Create `backend/scripts/seed-dev-catalog.sql` as a **dev-only, idempotent** script (never added to `db/migration/` so Flyway and production DBs remain untouched), respecting every constraint in `V1`–`V1_9`:
   - `departments`: rely on `V1` seeded rows (`women`, `men`, `kids`, `accessories`) with `ON CONFLICT (slug) DO NOTHING`.
   - `categories`: respect `uq_categories_department_slug` (`UNIQUE(department_id, slug)` from `V1_3`); add missing `accessories` categories (`bags-leather`, `essentials`) and `kids` (`shoes`) via `ON CONFLICT (department_id, slug) DO NOTHING`.
   - `subcategories`: respect `UNIQUE(category_id, slug)`; seed 10–12 subcategories across all 4 departments (`coats`, `dresses`, `knitwear`, `heels`, `leather-bags`, `tailoring`, `sneakers`, `kids-outerwear`, `small-leather`, `eyewear`).
   - `products`: use fixed deterministic `uuid_id` values (`ON CONFLICT (uuid_id) DO NOTHING`); seed 12 luxury atelier products across all 4 departments with `base_price > 0`, `original_price > 0`, `discount_percent` 0–30, mix of `is_new = TRUE` and `is_featured = TRUE`, prices both `< 100.00` and `>= 100.00` (to test normal shipping fee & free-shipping thresholds), plus realistic `material` and `care` copy.
   - `product_images`: fixed deterministic `id` UUIDs resolved via `(SELECT id FROM products WHERE uuid_id = ...)`, public HTTPS image URLs, `ON CONFLICT (id) DO NOTHING`.
   - `product_variants`: unique `MA-DEV-...` SKUs (`ON CONFLICT (sku) DO NOTHING`) across sizes `XS`–`XL` and color swatches (`color_name`, `color_hex`), positive stock (`stock_quantity >= 5`), plus at least one `price_override` variant.
   - `home_banners`: 3 active scheduled banners with deterministic `id` UUIDs (`is_active = TRUE`, `starts_at = NOW() - INTERVAL '1 day'`, `expires_at = NOW() + INTERVAL '90 days'`, `ON CONFLICT (id) DO NOTHING`).
   - `promotions`: 2 active promo codes matching Flutter's `BagPromoCodeInput` UI hint (`FIRST20`: `PERCENTAGE`, `20.00`, `min_order_amount = 0.00`, `max_discount_amount = 50.00`, `max_usage = 500`, `max_usage_per_user = 1`; `VIP10`: `FIXED_AMOUNT`, `10.00`, `min_order_amount = 50.00`, `max_usage = 500`, `max_usage_per_user = 3`), using `ON CONFLICT (code) DO NOTHING`.
   - `store_settings`: ensure default `MA Atelier` row exists with `exchange_rate_khr = 4100.00` (`WHERE NOT EXISTS (SELECT 1 FROM store_settings)`).
   - Optional local dev customer user (`id = '11111111-1111-1111-1111-111111111111'`, `email = 'dev.customer@ma-atelier.local'`, `role = 'ROLE_CUSTOMER'`, `ON CONFLICT (email) DO NOTHING`) + default Phnom Penh `user_addresses` row (`id = '22222222-2222-2222-2222-222222222222'`, `ST_SetSRID(ST_MakePoint(104.9211, 11.5524), 4326)`, `is_default = TRUE`, `ON CONFLICT DO NOTHING` guarded against `uq_user_addresses_single_default`).
2. Create `backend/scripts/seed-dev-catalog.ps1` (Windows PowerShell 5.1 compatible):
   - Parameters: `$ContainerName = "ma-ecommerce-postgres"`, `$DbUser = "ma_admin"`, `$DbName = "ma_ecommerce_db"`.
   - Verify container is running with `docker inspect`, stream `seed-dev-catalog.sql` via `Get-Content $seedSqlPath -Raw | docker exec -i $ContainerName psql -U $DbUser -d $DbName -v ON_ERROR_STOP=1`, verify `$LASTEXITCODE -eq 0`, and print seeded entity counts (`products`, `product_variants`, `home_banners`, `promotions`).

**Verify:**
Run `.\backend\scripts\seed-dev-catalog.ps1` twice against running `ma-ecommerce-postgres` and confirm exit code `0` and identical row counts across both runs.

---

### Task 5: Mobile API Integration Guide (`docs/FLUTTER_MOBILE_INTEGRATION_GUIDE.md`) & README Reference

**Files:**
- Create: `docs/FLUTTER_MOBILE_INTEGRATION_GUIDE.md`
- Modify: `backend/README.md`

**Implementation:**
1. Create `docs/FLUTTER_MOBILE_INTEGRATION_GUIDE.md` containing 7 clear, actionable sections tailored to `sengtri457/Ecormmerce_MA`:
   1. **Scope & Post-Payment Journey:** Clearly state that customer order fulfillment ends at **Payment Successful (`PAID`) -> Estimated Ship Date (`YYYY-MM-DD`) -> Refund Policy / Refund Request**, with **zero live delivery tracking, courier GPS, or dispatch map integration** (`delivery_tracking_logs` / courier endpoints are excluded from mobile).
   2. **Environment & Mobile Networking:** Base URLs (`http://10.0.2.2:8080` for Android emulator, `http://localhost:8080` for iOS simulator, LAN IP for physical devices), `APP_CORS_ALLOWED_ORIGINS` for Flutter Web/device preview, and Docker PostgreSQL local port note (`DB_PORT=5433` if local Postgres occupies `5432`).
   3. **Supabase Auth & `dio` Client Setup:** Using `supabase_flutter` on `SignUpScreen` with `data: {'full_name': fullName}`, attaching `Authorization: Bearer <accessToken>` in a `dio` interceptor, automatic first-login user provisioning in `UserProvisioningServiceImpl`, and local `dev-basic` UUID limitation note.
   4. **Response Envelopes & Error Handling:** Unwrapping `SuccessResponse<T>`, `PaginationResponse<T>`, and mapping `ErrorResponse` across `400`, `401`, `403` (e.g., review eligibility requires `PAID`/`DELIVERED`), `404`, `409` (stock conflict / duplicate order), and `429` (KHQR verify cooldown).
   5. **Screen-by-Endpoint Mapping & DTO Translation Table:** Exact endpoint table covering existing screens (`HomeScreen`, `CategoryScreen`, `ProductListScreen`, `ProductDetailScreen`, `RateProductBottomSheet`, `WishlistScreen`, `ShoppingBagScreen`, `UserProfileScreen`) and missing Flutter workflow screens (`CheckoutScreen`, `KhqrPaymentScreen`, `OrderHistoryScreen`, `OrderDetailScreen` showing `estimatedShipDate` & `refundEligibleUntil`, `RefundRequestScreen`, `SavedAddressesScreen`, `EditProfileScreen`), plus field translations (`basePrice` <-> `price`, `images[].imageUrl`, `'accessory'` -> `'accessories'`, required `recipientName` & `phone`, `CartResponse` shipping fields, `WishlistItemResponse.variants`, `UserResponse` counts, `estimatedShipDate`, `refundWindowDays`, `refundPolicySummary`, `refundEligibleUntil`).
   6. **Checkout (`Idempotency-Key`), Bakong KHQR Polling, Ship Date & Refund Policy Flow:**
      - Checkout calculates normal shipping fee (`\$2.50`, free `>= \$100.00`).
      - Generating one UUID `Idempotency-Key` per checkout attempt across retries (`POST /api/v1/checkout/place-order`) -> `POST /api/v1/payments/khqr/initiate` -> rendering `qrPayload` + `expiresAt` countdown + optional `deepLink` -> polling `POST /api/v1/payments/khqr/{orderId}/verify` at `>= 3s` intervals until `PAID`, `EXPIRED`, or `CANCELLED`.
      - On `PAID` Payment Successful & Order Detail screens: render `"Estimated Ship Date: YYYY-MM-DD"` from `estimatedShipDate` (no live tracking), display `refundPolicySummary` (`7`-day window from payment confirmation), and enable **Request Refund** (`POST /api/v1/orders/{orderId}/refund-request` with `Idempotency-Key`) while `Instant.now() <= refundEligibleUntil`.
   7. **Profile Screen Adaptation Matrix:** Removing saved-card `Payment Methods` (Bakong KHQR only), omitting live courier/delivery tracking rows, deferring `Notifications`, wiring `Customer Concierge` to `GET /api/v1/storefront/settings` (`supportEmail`/`supportPhone`), displaying Refund Policy (`refundPolicySummary`), and pointing `Invoices & Receipts` to paid order details (`GET /api/v1/orders/{orderId}`).
2. Add brief links in `backend/README.md` referencing `backend/scripts/seed-dev-catalog.ps1` and `docs/FLUTTER_MOBILE_INTEGRATION_GUIDE.md`.

---

### Task 6: Final Verification & PR Preparation

**Verify:**
1. From `backend/`, run the full Maven test suite:
   ```powershell
   .\mvnw.cmd test
   ```
   Confirm 0 failures, 0 errors, and 0 skipped tests.
2. Run `.\backend\scripts\seed-dev-catalog.ps1` twice against local Docker PostgreSQL (when running) to confirm clean execution and idempotency.
3. Verify `git status -sb` shows only intended files (no `.env`, no `.agents/`, no `AGENTS.md`), create branch `feat/flutter-mobile-integration-readiness` from `development`, commit with Conventional Commits + `Co-Authored-By: DeepSeek V4.1 Flash 1214 Free <noreply@opencode.ai>`, and open a PR targeting `development`.
