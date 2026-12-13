> [!NOTE] Historical document
> Pre-implementation tri-project playbook retained for historical context. Active backend contracts and delivery backlog live in [API_CONTRACT_AND_DATABASE_SCHEMA.md](API_CONTRACT_AND_DATABASE_SCHEMA.md) and [docs/ecommerce-ma-backend-issue-backlog/README.md](ecommerce-ma-backend-issue-backlog/README.md).

# Step-by-Step Implementation Journey: Tri-Project Execution Playbook

**Target Ecosystem**:
1. `ecommerce-MA-backend` (Spring Boot 3.3+, Java 21, PostgreSQL 16 + PostGIS, Supabase Auth & Realtime)
2. `ecommerce-MA-admin-portal` (Angular 21, Signals, Tailwind, Spartan UI, TanStack Query/Table, Mapbox GL)
3. `ecormmerce_ma` (Flutter Mobile, Dio, Supabase Flutter, Bakong KHQR, Mapbox/FlutterMap)

---

## 1. Journey Architecture & Dependency Graph

```mermaid
flowchart TD
    subgraph Phase0 ["Phase 0: Infrastructure"]
        P0_1["0.1 Docker Compose (PostGIS + Redis)"]
        P0_2["0.2 DB Initialization (V1.0 DDL + V1.1 Audit Fixes)"]
        P0_3["0.3 Supabase Project & Auth Configuration"]
    end

    subgraph Phase1 ["Phase 1: Backend Scaffolding"]
        P1_1["1.1 Spring Boot 3.3 Bootstrap (pom.xml & config)"]
        P1_2["1.2 Supabase RS256 JWT Security Filter"]
        P1_3["1.3 JPA Entities & PostGIS Spatial Repositories"]
    end

    subgraph Phase2 ["Phase 2: Taxonomy & Catalog Convergence"]
        P2_1["2.1 Spring Boot Catalog & Taxonomy APIs"]
        P2_2["2.2 Admin Portal: 3-Tier Taxonomy & Live CatalogApi"]
        P2_3["2.3 Mobile: Dio Client & Live Catalog Integration"]
    end

    subgraph Phase3 ["Phase 3: Shopping Bag & Checkout Engine"]
        P3_1["3.1 Mobile: CartItem variantId & UserAddress Refactor"]
        P3_2["3.2 Backend: Pessimistic Stock Reservation Service"]
        P3_3["3.3 Mobile: Build Full CheckoutScreen UI"]
    end

    subgraph Phase4 ["Phase 4: Bakong KHQR Payments & Orders"]
        P4_1["4.1 Backend: Bakong KHQR Generator & Payment Polling"]
        P4_2["4.2 Backend: Auto-Restock Cron for Expired Orders"]
        P4_3["4.3 Mobile: Build KhqrPaymentScreen & Order History"]
    end

    subgraph Phase5 ["Phase 5: Fulfillment & Realtime Dispatch Map"]
        P5_1["5.1 Admin: Upgrade Order Pipeline to 9 Canonical States"]
        P5_2["5.2 Backend: PostGIS Nearest Courier Proximity Query"]
        P5_3["5.3 Mobile & Admin: Live GPS Realtime Telemetry Map"]
    end

    subgraph Phase6 ["Phase 6: Production Cutover"]
        P6_1["6.1 Admin: Disable MockDbService (useMockData: false)"]
        P6_2["6.2 Mobile: Deprecate MockDataService"]
        P6_3["6.3 End-to-End System Smoke Test"]
    end

    Phase0 --> Phase1 --> Phase2 --> Phase3 --> Phase4 --> Phase5 --> Phase6
```

---

## Phase 0: Infrastructure & Database Initialization

### Objective
Get local PostgreSQL with PostGIS, Redis, and Supabase Auth credentials running with the complete 23-table canonical schema.

- [ ] **Step 0.1: Create Local Docker Compose**
  - **File**: `ecommerce-MA-backend/docker-compose.yml`
  - **Action**: Provision PostgreSQL 16 with PostGIS 3.4 (`postgis/postgis:16-3.4`) on port 5432 and Redis 7.2 on port 6379.
  - **Agent Command to Run**:
    ```bash
    cd ecommerce-MA-backend && docker compose up -d
    ```
  - **Verification**: `docker ps` shows both containers healthy.

- [ ] **Step 0.2: Execute Canonical DDL & Audit Fixes**
  - **Files**: 
    1. [`docs/DATABASE_CANONICAL_SCHEMA.md`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/docs/DATABASE_CANONICAL_SCHEMA.md) (Base 20 tables)
    2. [`docs/V1_1__database_audit_fixes.sql`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/docs/V1_1__database_audit_fixes.sql) (Soft-deletes, settings, promotions cap, stock release function)
  - **Action**: Execute both SQL scripts into `ma_ecommerce_db`.
  - **Verification**: Run `SELECT table_name FROM information_schema.tables WHERE table_schema='public';` — verify 23 tables exist.

- [ ] **Step 0.3: Supabase Auth Project Setup**
  - **Action**: 
    - Retrieve Supabase project URL and anon public key.
    - Copy JWKS URL: `https://<your-project>.supabase.co/auth/v1/.well-known/jwks.json`.
    - Create test users in Supabase Dashboard with role metadata:
      - Admin: `app_metadata: { "role": "ROLE_ADMIN" }`
      - Customer: `app_metadata: { "role": "ROLE_CUSTOMER" }`
      - Courier: `app_metadata: { "role": "ROLE_COURIER" }`

---

## Phase 1: Spring Boot Backend Core Scaffolding

### Objective
Create a working, compilable Spring Boot 3.3+ backend with Supabase OAuth2 resource server validation and JPA entities.

- [ ] **Step 1.1: Initialize Spring Boot Project**
  - **Directory**: `ecommerce-MA-backend/`
  - **Files to Create**:
    - `pom.xml` (Dependencies: Spring Web, Security, Data JPA, OAuth2 Resource Server, PostgreSQL, Hibernate Spatial, Redis, Lombok, Flyway).
    - `src/main/resources/application.yml` (Configuring datasource, Hibernate spatial dialect, and Supabase JWKS URI).
    - `src/main/java/com/ma/ecommerce/EcommerceBackendApplication.java`
  - **Verification**: Run `./mvnw clean package` or `mvn test` without compilation errors.

- [ ] **Step 1.2: Implement Supabase JWT Security Filter**
  - **Files to Create**:
    - `com.ma.ecommerce.config.SecurityConfig`
    - `com.ma.ecommerce.config.SupabaseJwtAuthConverter`
  - **Logic**: Extract `app_metadata.role` from the incoming Supabase RS256 JWT and map to Spring Security `GrantedAuthority` (`ROLE_ADMIN`, `ROLE_CUSTOMER`, `ROLE_COURIER`).
  - **Verification**:
    - Sending a request to `/api/v1/admin/orders` without a token returns `401 Unauthorized`.
    - Sending a request with customer token returns `403 Forbidden`.
    - Sending a request with admin token returns `200 OK`.

- [ ] **Step 1.3: Generate Core Domain Entities & Repositories**
  - **Package**: `com.ma.ecommerce.domain`
  - **Entities**:
    - `DepartmentEntity`, `CategoryEntity`, `SubcategoryEntity`
    - `ProductEntity` (Dual ID: `Long id` + `UUID uuidId`, `is_active`, `deleted_at`)
    - `ProductVariantEntity` (`stock_quantity`, `sku`, `color_name`, `size`)
    - `OrderEntity` & `OrderItemEntity`
    - `CourierProfileEntity` & `DeliveryTrackingLogEntity` (PostGIS `Point` geometry)
  - **Verification**: Application boots and Hibernate validates entities against Postgres schema.

---

## Phase 2: Taxonomy & Catalog Convergence

### Objective
Expose real catalog APIs from Spring Boot, update the Admin Portal Product Editor to use the 3-tier taxonomy, and connect Flutter mobile to live products.

- [ ] **Step 2.1: Spring Boot Catalog & Taxonomy Controllers**
  - **Endpoints**:
    - `GET /api/v1/departments` (Returns nested tree: Department → Categories → Subcategories).
    - `GET /api/v1/catalog/products` (Paginated, filtered by department, category, trigram fuzzy search).
    - `GET /api/v1/catalog/products/{id}` (Find by integer ID or UUID).
    - `POST /api/v1/admin/products` & `PUT /api/v1/admin/products/{id}`.
    - `PATCH /api/v1/admin/variants/{id}/stock` (Inline stock update).
  - **Verification**: `curl -X GET http://localhost:8080/api/v1/departments` returns seeded JSON hierarchy.

- [ ] **Step 2.2: Refactor Admin Portal Product Editor & Categories Page**
  - **Target Project**: `ecommerce-MA-admin-portal`
  - **Files to Modify**:
    - [`src/app/models/product.ts`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-admin-portal/src/app/models/product.ts): Add `subcategoryId: string`.
    - [`src/app/api/taxonomy.api.ts`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-admin-portal/src/app/api): Create API client for `/admin/taxonomy/tree`.
    - [`product-editor.page.ts`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-admin-portal/src/app/features/products/product-editor.page.ts): Replace static select options with cascaded Department → Category → Subcategory selector.
  - **Verification**: Creating a product in the Admin Portal stores a real row in `products` with valid `subcategory_id`.

- [ ] **Step 2.3: Connect Flutter Mobile Catalog to Live API**
  - **Target Project**: `ecormmerce_ma`
  - **Action**:
    - Create `lib/services/api_client.dart` with `Dio`.
    - Create `lib/services/catalog_service.dart`.
    - Replace `MockDataService.products` in `home_screen.dart` and `product_list_screen.dart` with data fetched via `CatalogService`.
  - **Verification**: Flutter mobile displays live product titles, images, and prices loaded directly from Spring Boot.

---

## Phase 3: Shopping Bag, Concurrency & Checkout Screen

### Objective
Migrate the mobile shopping bag to variant UUIDs, implement pessimistic stock locking on the backend, and build the missing mobile `CheckoutScreen`.

- [ ] **Step 3.1: Mobile Data Model Migration**
  - **Target Project**: `ecormmerce_ma`
  - **Files to Modify**:
    - [`lib/models/cart_item.dart`](file:///d:/Sv23/Flutter/MA/ecormmerce_ma/lib/models/cart_item.dart): Add `variantId: String` (UUID).
    - Consolidate `ShippingAddress` and `UserAddress` into canonical `lib/models/user_address.dart`.
  - **Verification**: Tapping a color swatch and size chip in `product_detail_screen.dart` passes the chosen `variantId` into `CartItem`.

- [ ] **Step 3.2: Backend Cart & Pessimistic Stock Lock Service**
  - **Target Project**: `ecommerce-MA-backend`
  - **Files to Create**:
    - `com.ma.ecommerce.service.InventoryService`:
      ```java
      @Transactional
      public void reserveStock(UUID variantId, int quantity) {
          ProductVariantEntity variant = variantRepository.findByIdWithPessimisticLock(variantId)
              .orElseThrow(() -> new NotFoundException("Variant not found"));
          if (variant.getStockQuantity() < quantity) {
              throw new InsufficientStockException("Insufficient stock for SKU: " + variant.getSku());
          }
          variant.setStockQuantity(variant.getStockQuantity() - quantity);
          variantRepository.save(variant);
      }
      ```
    - `com.ma.ecommerce.controller.customer.CartController` (`GET/POST/PATCH/DELETE /api/v1/cart`).
    - `com.ma.ecommerce.controller.customer.CheckoutController` (`POST /api/v1/checkout/preview`).
  - **Verification**: Run parallel concurrency test with 2 threads requesting 1 remaining stock item; exactly 1 succeeds, and the other receives HTTP `409 Conflict`.

- [ ] **Step 3.3: Implement Mobile `CheckoutScreen`**
  - **Target Project**: `ecormmerce_ma`
  - **Files to Create**:
    - `lib/screens/checkout/checkout_screen.dart`
    - `lib/screens/checkout/widgets/delivery_address_selector.dart`
    - `lib/screens/checkout/widgets/payment_method_selector.dart`
    - `lib/screens/checkout/widgets/checkout_order_summary.dart`
  - **Action**: Replace `_showCheckoutDialog()` in [`shopping_bag_screen.dart`](file:///d:/Sv23/Flutter/MA/ecormmerce_ma/lib/screens/bag/shopping_bag_screen.dart#L143) with `Navigator.push(context, MaterialPageRoute(builder: (_) => const CheckoutScreen()))`.
  - **Verification**: Tapping "Proceed to Checkout" opens the full screen, displays saved address, calculates discount code, and shows the order total.

---

## Phase 4: Bakong KHQR Engine & Payment State Machine

### Objective
Generate dynamic EMVCo Bakong KHQR codes, verify payments via MD5 polling/realtime broadcast, and release stock on timeout.

- [ ] **Step 4.1: Implement Backend Bakong KHQR Engine**
  - **Target Project**: `ecommerce-MA-backend`
  - **Files to Create**:
    - `com.ma.ecommerce.service.BakongKhqrService`
    - `POST /api/v1/checkout/place-order`:
      - Deducts stock via `InventoryService`.
      - Creates `OrderEntity` in status `PAYMENT_PENDING`.
      - Generates dynamic KHQR string, MD5 hash, and 15-minute expiration timestamp.
    - `GET /api/v1/orders/{id}/check-payment`: Returns payment status by checking transaction MD5.
    - `POST /api/v1/test/simulate-bakong-payment/{orderId}`: Demo helper flipping order to `PAID` and emitting a Supabase Realtime event.
  - **Verification**: Call `place-order`, verify response contains valid KHQR payload with `md5` and `qrString`.

- [ ] **Step 4.2: Expired Order Auto-Restock Scheduled Worker**
  - **Target Project**: `ecommerce-MA-backend`
  - **Files to Create**:
    - `com.ma.ecommerce.scheduler.OrderTimeoutScheduler`:
      ```java
      @Scheduled(fixedRate = 60000)
      public void releaseExpiredOrders() {
          int count = jdbcTemplate.queryForObject("SELECT fn_release_expired_khqr_orders()", Integer.class);
          if (count > 0) log.info("Released stock for {} expired orders", count);
      }
      ```
  - **Verification**: Create an order with `khqr_expires_at = NOW() - 1 minute`; verify the worker updates status to `CANCELLED` and increments variant stock back up.

- [ ] **Step 4.3: Implement Mobile `KhqrPaymentScreen` & Order History**
  - **Target Project**: `ecormmerce_ma`
  - **Files to Create**:
    - `lib/screens/checkout/khqr_payment_screen.dart`: Renders QR with `qr_flutter`, shows countdown timer, deep link button to Bakong app, and listens to Supabase channel `order:{id}`.
    - `lib/screens/order/order_history_screen.dart` & `order_detail_screen.dart`.
  - **Verification**: After placing an order, mobile renders the KHQR code; when simulated payment fires, mobile automatically navigates to Order Success.

---

## Phase 5: Fulfillment, Dispatch & Live Map Tracking

### Objective
Align Admin Portal order state machine to all 9 canonical states, implement PostGIS proximity courier dispatch, and stream live GPS coordinates to mobile and admin maps.

- [ ] **Step 5.1: Align Admin Portal Order Status Pipeline**
  - **Target Project**: `ecommerce-MA-admin-portal`
  - **Files to Modify**:
    - [`src/app/models/order.ts`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-admin-portal/src/app/models/order.ts): Add `READY_FOR_PICKUP`, `OUT_FOR_DELIVERY`, and `REFUNDED` to `OrderStatus` and `ORDER_TRANSITIONS`.
    - [`status-badge.component.ts`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-admin-portal/src/app/shared/status-badge/status-badge.component.ts): Add styling for new statuses.
  - **Verification**: In Orders page, admin can transition order from `PAID` → `PROCESSING` → `READY_FOR_PICKUP`.

- [ ] **Step 5.2: Backend PostGIS Nearest Courier Proximity Query**
  - **Target Project**: `ecommerce-MA-backend`
  - **Files to Create**:
    - `GET /api/v1/admin/orders/{id}/courier-suggestions`:
      ```sql
      SELECT c.user_id, u.full_name, c.vehicle_type, c.plate_number,
             ST_Distance(c.current_location::geography, o.pickup_location::geography) AS distance_meters
      FROM courier_profiles c
      JOIN users u ON u.id = c.user_id
      JOIN orders o ON o.id = :orderId
      WHERE c.is_online = TRUE
        AND ST_DWithin(c.current_location::geography, o.pickup_location::geography, 10000)
      ORDER BY distance_meters ASC LIMIT 5;
      ```
    - `POST /api/v1/admin/orders/{id}/assign-courier`: Assigns courier, updates order to `DISPATCHED`.
  - **Verification**: Admin courier assignment modal populates with real nearest couriers calculated via PostGIS.

- [ ] **Step 5.3: Live Realtime Courier GPS Telemetry**
  - **Target Projects**: `ecormmerce_ma` & `ecommerce-MA-admin-portal`
  - **Action**:
    - Backend creates Supabase Realtime channel `tracking:order:{orderId}`.
    - Courier mobile broadcasts GPS updates (`lat`, `lng`, `bearing`, `speed`).
    - Admin `DispatchMapPage` (Mapbox GL JS) renders courier moving icon with smooth bearing rotation.
    - Mobile `OrderTrackingScreen` (`flutter_map`) displays vehicle moving along the route polyline.
  - **Verification**: Emitting simulated coordinates moves the courier marker on both the Admin Dispatch Map and Customer Mobile App in sub-50ms.

---

## Phase 6: Production Cutover & Final Verification

### Objective
Disable all mock data services, configure environment secrets, and perform full smoke tests.

- [ ] **Step 6.1: Admin Portal Live Switch**
  - **File**: `ecommerce-MA-admin-portal/src/environments/environment.development.ts`
  - **Action**: Set `useMockData: false`, point `apiBaseUrl: 'http://localhost:8080/api/v1'`, and provide valid Supabase credentials.
  - **Verification**: Admin Portal loads products, orders, and KPI charts directly from Spring Boot.

- [ ] **Step 6.2: Mobile App Production Switch**
  - **File**: `ecormmerce_ma/lib/main.dart`
  - **Action**: Remove `MockDataService().initialize()`; initialize `Supabase.initialize()` and `ApiClient()`.
  - **Verification**: Mobile boots cleanly, signs in via Supabase Auth, and streams live catalog.

- [ ] **Step 6.3: End-to-End System Smoke Test**
  1. Customer signs in on Mobile.
  2. Customer adds item to cart and proceeds through `CheckoutScreen`.
  3. Mobile renders Bakong KHQR; payment is confirmed.
  4. Admin Portal immediately shows new order in `PAID` tab.
  5. Admin transitions order to `PROCESSING` → `READY_FOR_PICKUP`.
  6. Admin assigns nearest courier via PostGIS; order flips to `DISPATCHED`.
  7. Courier updates status to `OUT_FOR_DELIVERY`; Customer Mobile Map tracks vehicle to destination.
  8. Courier marks `DELIVERED`; Order completes and moves to history.
