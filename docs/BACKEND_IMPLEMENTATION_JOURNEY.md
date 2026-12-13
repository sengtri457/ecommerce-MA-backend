> [!NOTE] Historical document
> Pre-implementation planning guide retained for historical context. Current implementation details live in [ReadMe.md](../ReadMe.md) and [API_CONTRACT_AND_DATABASE_SCHEMA.md](API_CONTRACT_AND_DATABASE_SCHEMA.md).

# Backend Implementation Journey: Phase-by-Phase Execution Guide

**Target Repository**: `ecommerce-MA-backend`  
**Tech Stack**: Spring Boot 3.3+ (Java 21), PostgreSQL 16 + PostGIS 3.4, Supabase Auth (RS256 JWT) & Realtime, Redis 7.2, Bakong KHQR Engine.  
**Authoritative Specifications**:
- Schema: [`docs/DATABASE_CANONICAL_SCHEMA.md`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/docs/DATABASE_CANONICAL_SCHEMA.md)
- Fixes: [`docs/V1_1__database_audit_fixes.sql`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/docs/V1_1__database_audit_fixes.sql)
- Contracts: [`docs/API_CONTRACT_AND_DATABASE_SCHEMA.md`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/docs/API_CONTRACT_AND_DATABASE_SCHEMA.md)

---

## Phase 1: Infrastructure & Database Provisioning

### Goal
Spin up local containerized PostgreSQL with PostGIS, Redis, and execute the full canonical schema.

- [ ] **Step 1.1: Docker Compose Setup**
  - **File**: `docker-compose.yml`
  - **Content**:
    - Image: `postgis/postgis:16-3.4` (Port 5432, DB `ma_ecommerce_db`, User `ma_admin`).
    - Image: `redis:7.2-alpine` (Port 6379).
  - **Command**:
    ```bash
    docker compose up -d
    ```
  - **Verification**: `docker compose ps` shows both services running and healthy.

- [ ] **Step 1.2: Database Schema & Audit Patch Execution**
  - **Action**: Execute in order into `ma_ecommerce_db`:
    1. `docs/DATABASE_CANONICAL_SCHEMA.md` (Base 20 tables & extensions).
    2. `docs/V1_1__database_audit_fixes.sql` (Soft-delete columns, settings tables, promo cap, stock release function).
  - **Verification Query**:
    ```sql
    SELECT table_name FROM information_schema.tables WHERE table_schema='public';
    ```
    Ensure 23 tables exist (`users`, `products`, `product_variants`, `orders`, `store_settings`, `api_keys`, `webhook_subscriptions`, etc.).

---

## Phase 2: Spring Boot Project Bootstrap & Configuration

### Goal
Scaffold the Maven project structure and register spatial and caching configurations.

- [ ] **Step 2.1: Maven `pom.xml` Initialization**
  - **File**: `pom.xml`
  - **Key Dependencies**:
    - `spring-boot-starter-web`, `spring-boot-starter-security`, `spring-boot-starter-oauth2-resource-server`
    - `spring-boot-starter-data-jpa`, `postgresql`, `hibernate-spatial` (version `6.5.3.Final`)
    - `spring-boot-starter-data-redis`, `flyway-core`, `flyway-database-postgresql`, `lombok`
  - **Verification**: Run `mvn clean compile` without errors.

- [ ] **Step 2.2: Application Configuration (`application.yml`)**
  - **File**: `src/main/resources/application.yml`
  - **Configuration**:
    ```yaml
    server:
      port: 8080
      servlet:
        context-path: /
    spring:
      datasource:
        url: jdbc:postgresql://localhost:5432/ma_ecommerce_db
        username: ma_admin
        password: ma_secret_password_2026
      jpa:
        hibernate:
          ddl-auto: validate
        properties:
          hibernate:
            dialect: org.hibernate.spatial.dialect.postgis.PostgisPG95Dialect
      security:
        oauth2:
          resourceserver:
            jwt:
              jwk-set-uri: ${SUPABASE_JWKS_URI:https://<your-project>.supabase.co/auth/v1/.well-known/jwks.json}
      data:
        redis:
          host: localhost
          port: 6379
    ```

- [ ] **Step 2.3: PostGIS & Redis Config Beans**
  - **Files**:
    - `com.ma.ecommerce.config.PostGisConfig` (Registers JTS Geometry Jackson module so points serialize to JSON `{ "latitude": ..., "longitude": ... }`).
    - `com.ma.ecommerce.config.RedisConfig` (Configures `RedisCacheManager` with 1-hour TTL for catalog queries).

---

## Phase 3: Security & Supabase JWT Authentication

### Goal
Implement OAuth2 resource server security validating Supabase tokens and enforcing role-based permissions.

- [ ] **Step 3.1: Supabase JWT Converter**
  - **File**: `com.ma.ecommerce.security.SupabaseJwtAuthConverter`
  - **Logic**: Reads `jwt.getClaimAsMap("app_metadata")`, extracts `"role"`, and returns `SimpleGrantedAuthority("ROLE_ADMIN")` or `"ROLE_CUSTOMER"`.

- [ ] **Step 3.2: Security Filter Chain & CORS**
  - **File**: `com.ma.ecommerce.config.SecurityConfig`
  - **Rules**:
    - Allow public: `GET /api/v1/departments/**`, `GET /api/v1/catalog/**`, `POST /api/v1/test/**`.
    - Protected Customer: `/api/v1/cart/**`, `/api/v1/checkout/**`, `/api/v1/orders/**` (`hasRole('CUSTOMER')`).
    - Protected Admin: `/api/v1/admin/**` (`hasRole('ADMIN')`).
    - CORS: Allow `http://localhost:4200` (Angular) with `Authorization` and `Content-Type` headers.

---

## Phase 4: JPA Entities & Repositories

### Goal
Build the data layer mapping to the canonical schema.

- [ ] **Step 4.1: Taxonomy Entities**
  - `DepartmentEntity`, `CategoryEntity`, `SubcategoryEntity`.
- [ ] **Step 4.2: Catalog & Variant Entities**
  - `ProductEntity`:
    - `@Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;` (for mobile).
    - `@Column(name = "uuid_id") UUID uuidId;` (for admin).
    - `is_active`, `deleted_at`.
  - `ProductVariantEntity` (`sku`, `stock_quantity`, `color_name`, `color_hex`, `size`).
- [ ] **Step 4.3: Order & Spatial Repositories**
  - `OrderEntity` & `OrderItemEntity` with snapshot columns.
  - `CourierProfileEntity` with `Point current_location`.
  - `CourierRepository`: Add PostGIS proximity query:
    ```java
    @Query(value = "SELECT c.* FROM courier_profiles c " +
                   "WHERE c.is_online = true AND " +
                   "ST_DWithin(c.current_location::geography, :pickupPoint::geography, :radiusMeters) " +
                   "ORDER BY ST_Distance(c.current_location::geography, :pickupPoint::geography) ASC " +
                   "LIMIT 5", nativeQuery = true)
    List<CourierProfileEntity> findNearestCouriers(@Param("pickupPoint") Point pickup, @Param("radiusMeters") double radius);
    ```

---

## Phase 5: Catalog, Taxonomy & Inventory Services

### Goal
Provide public APIs for store taxonomy, catalog browsing, and variant-level stock management.

- [ ] **Step 5.1: Taxonomy & Catalog Controllers**
  - `GET /api/v1/departments`: Returns tree for Flutter and Admin.
  - `GET /api/v1/catalog/products`: Paginated, trigram fuzzy search (`pg_trgm`).
  - `GET /api/v1/catalog/products/{id}`: Supports both integer `id` and `uuid_id`.

- [ ] **Step 5.2: Admin Catalog & Stock Matrix Endpoints**
  - `POST /api/v1/admin/products`: Creates product with subcategoryId.
  - `PUT /api/v1/admin/products/{id}`: Updates product.
  - `PATCH /api/v1/admin/variants/{id}/stock`: Updates `stock_quantity`.

- [ ] **Step 5.3: Concurrency-Safe Inventory Service**
  - `com.ma.ecommerce.service.InventoryService`:
    ```java
    @Transactional
    public void deductStock(UUID variantId, int qty) {
        ProductVariantEntity variant = variantRepository.findByIdWithPessimisticLock(variantId)
            .orElseThrow(() -> new NotFoundException("Variant not found"));
        if (variant.getStockQuantity() < qty) {
            throw new InsufficientStockException("Out of stock for SKU: " + variant.getSku());
        }
        variant.setStockQuantity(variant.getStockQuantity() - qty);
        variantRepository.save(variant);
    }
    ```

---

## Phase 6: Checkout, Orders & Bakong KHQR Engine

### Goal
Implement atomic checkout, dynamic KHQR code generation, and payment status verification.

- [ ] **Step 6.1: Cart & Checkout Preview**
  - `GET /api/v1/cart`, `POST /api/v1/cart/items`, `DELETE /api/v1/cart/items/{id}`.
  - `POST /api/v1/checkout/preview`: Pre-validates address, coupons, and returns totals.

- [ ] **Step 6.2: Bakong KHQR Service & Order Placement**
  - `com.ma.ecommerce.service.BakongKhqrService`: Generates EMVCo QR string and MD5 hash.
  - `POST /api/v1/checkout/place-order`:
    1. Deducts stock via `InventoryService`.
    2. Inserts `orders` with `status = PAYMENT_PENDING` and 15-minute expiration.
    3. Returns KHQR string, MD5, and deep link.

- [ ] **Step 6.3: Payment Verification & Broadcast**
  - `GET /api/v1/orders/{id}/check-payment`: Polls payment status by MD5.
  - `POST /api/v1/test/simulate-bakong-payment/{orderId}`: Demo helper setting order to `PAID`.
  - Emit Supabase Realtime broadcast on channel `order:{id}` when paid.

- [ ] **Step 6.4: Expired Orders Auto-Restock Scheduled Worker**
  - `com.ma.ecommerce.scheduler.OrderTimeoutScheduler`: Runs every 60 seconds calling `SELECT fn_release_expired_khqr_orders();`.

---

## Phase 7: Fulfillment & Dispatch Engine

### Goal
Support order transitions, courier assignment, and live location updates.

- [ ] **Step 7.1: Order State Machine Service**
  - Enforce transitions across 9 canonical states (`PAYMENT_PENDING`, `PAID`, `PROCESSING`, `READY_FOR_PICKUP`, `DISPATCHED`, `OUT_FOR_DELIVERY`, `DELIVERED`, `CANCELLED`, `REFUNDED`).
  - Record history in `order_status_history`.

- [ ] **Step 7.2: Admin Dispatch Endpoints**
  - `GET /api/v1/admin/orders`: Filterable by status and page.
  - `POST /api/v1/admin/orders/{id}/transition`: Advances status.
  - `GET /api/v1/admin/orders/{id}/courier-suggestions`: Returns 5 closest drivers via PostGIS.
  - `POST /api/v1/admin/orders/{id}/assign-courier`: Assigns courier and transitions to `DISPATCHED`.

- [ ] **Step 7.3: Realtime Tracking Endpoint**
  - `GET /api/v1/orders/{id}/tracking`: Returns warehouse location, destination coordinates, courier details, and route polyline.

---

## Phase 8: Admin Analytics, Settings & Webhooks

### Goal
Provide endpoints for dashboard KPIs and merchant configuration.

- [ ] **Step 8.1: Analytics Endpoints**
  - `GET /api/v1/admin/analytics/summary`: Returns total revenue, growth %, active orders, low stock count.
  - `GET /api/v1/admin/analytics/revenue?range=30d`: Daily revenue for ECharts.

- [ ] **Step 8.2: Settings & Webhook Endpoints**
  - `GET / PUT /api/v1/admin/settings/profile`: Store profile configuration.
  - `GET / POST / DELETE /api/v1/admin/settings/api-keys`: API key management.
  - `GET / POST / DELETE /api/v1/admin/settings/webhooks`: Outbound webhook subscriptions.
