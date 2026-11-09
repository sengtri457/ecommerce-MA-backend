# Spring Boot Team Execution & Collaboration Guide: Conflict-Free Implementation

**Project**: MA Luxury E-Commerce Platform (`ecommerce-MA-backend`)  
**Backend Stack**: Spring Boot 4.1.2 (Java 21 LTS) + PostgreSQL 17 + PostGIS 3.4 + Supabase  
**Audience**: Spring Boot Backend Developers  
**Governing Git Policy**: [`contribution.md`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/contribution.md)  
**Authoritative Schema**: [`docs/DATABASE_CANONICAL_SCHEMA.md`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/docs/DATABASE_CANONICAL_SCHEMA.md)  
**Document Version**: 1.0.0 (Production Release)  

---

## 1. Executive Summary & Infrastructure Baseline

The **Supabase Specialist** has already provisioned and audited the entire cloud infrastructure on project **`wmidqpesnfgeqvhtgemj`** (`ap-northeast-1`):
1. **24 Canonical E-Commerce Tables** are live in PostgreSQL schema `public` with Row Level Security (RLS) active.
2. **Flyway History Table (`public.flyway_schema_history`)** is initialized at **Baseline Version `1.2`**.
3. **Direct PostgREST table mutations are mechanically blocked** from public clients (`anon` and `authenticated`). All business logic and transactional mutations MUST be handled by your Spring Boot REST APIs.
4. **Storage Buckets & Realtime Channels** are live:
   - `catalog-media`: Public CDN bucket for product and category photos.
   - `delivery-proofs`: Private bucket for courier proof photos.
   - `tracking:order:<order_id>`: WebSockets channel for 1–3s courier GPS map streaming.

Your objective as the **Spring Boot Team** is to implement the domain modules in `backend/src/main/java/com/ma/backend/modules/` without merge conflicts, schema collisions, or Git violations.

---

## 2. Strict Git Collaboration & Conflict Prevention Rules

In strict compliance with [`contribution.md`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/contribution.md):

```
origin/development
        |
        +---> git checkout -b feat/catalog-module
                    |
              (Implement Entities, Repositories, Services, Controllers)
                    |
              (Run Tests: .\mvnw.cmd test-compile)
                    |
              git commit -m "feat(catalog): implement product CRUD and fuzzy search"
                    |
              git fetch origin development
              git merge origin/development (Resolve any local conflicts)
                    |
              git push -u origin feat/catalog-module
                    |
              (Submit Pull Request targeting 'development')
```

### 🚨 Golden Git Guardrails
1. **Target Branch is STRICTLY `development`**:
   - Every feature branch MUST branch from `origin/development`.
   - Every Pull Request MUST target `development`.
2. **`main` is STRICTLY PROHIBITED**:
   - ❌ **NEVER** checkout `main`.
   - ❌ **NEVER** pull from `main`.
   - ❌ **NEVER** merge into `main`.
   - ❌ **NEVER** push to `main`.
   - ❌ **NEVER** open a Pull Request targeting `main`.
   - *Note*: An automated pre-push hook (`.githooks/pre-push`) and CI check will hard-fail if any command targets `main`.
3. **Activate Git Hooks Locally**:
   Run this command once in your terminal:
   ```bash
   git config core.hooksPath .githooks
   ```
4. **Branch Naming Standard**:
   - `feat/<module-name>` (e.g., `feat/catalog-module`, `feat/order-checkout`)
   - `fix/<bug-name>`
   - `test/<test-name>`

---

## 3. Database & Flyway Migration Protocol

### Rule 1: Hibernate DDL Auto is Locked to `validate`
In `application.properties` and `application-supabase.properties`:
```properties
spring.jpa.hibernate.ddl-auto=validate
```
Hibernate will **never** alter or create tables automatically. If a Java `@Entity` doesn't match the database schema, the app will fail fast at startup.

### Rule 2: Flyway Sequential Versioning
- Existing migrations:
  - `V1__initial_schema.sql` (20 base tables)
  - `V1_1__database_audit_fixes.sql` (4 audit tables, soft delete)
  - `V1_2__security_and_rls_guardrails.sql` (PostgREST mutation locks & RLS)
- If your feature requires new tables or columns:
  - Name your migration: `V1_3__<description>.sql`, `V1_4__...`
  - Put it in `backend/src/main/resources/db/migration/`
  - **Never edit an existing migration file (`V1`, `V1_1`, `V1_2`)**.
  - **Never use the Supabase Dashboard SQL Editor to modify tables directly**.

---

## 4. Local Development: How to Run the Backend

### Mode A: Zero-Cloud Offline Mode (No Internet / In-Memory Mock Auth)
Used for rapid unit testing and feature scaffolding without needing Supabase:
```properties
# In application.properties:
app.security.mode=dev-basic
```
Run:
```powershell
cd backend
.\mvnw.cmd spring-boot:run
```
* Mock accounts: `admin:admin123` (`ROLE_ADMIN`), `customer:customer123` (`ROLE_CUSTOMER`), `staff:staff123` (`ROLE_STAFF`).
* Test API endpoints using Basic Auth or browse the interactive documentation at `http://localhost:8080/scalar`.

---

### Mode B: Connected to Live Supabase Cloud
Connects to the live Supabase PostgreSQL 17 database and validates asymmetric RS256 JWT tokens via JWKS:

1. Create or verify `.env` in the project root:
   ```properties
   SPRING_PROFILES_ACTIVE=supabase
   SUPABASE_PROJECT_REF=wmidqpesnfgeqvhtgemj
   SUPABASE_URL=https://wmidqpesnfgeqvhtgemj.supabase.co
   SUPABASE_DB_HOST=aws-0-ap-northeast-1.pooler.supabase.com
   SUPABASE_DB_PORT=5432
   SUPABASE_DB_NAME=postgres
   SUPABASE_DB_USER=postgres.wmidqpesnfgeqvhtgemj
   SUPABASE_DB_PASSWORD=your-database-password-here
   APP_SECURITY_MODE=supabase-jwt
   ```

2. Run with Maven:
   ```powershell
   cd backend
   .\mvnw.cmd spring-boot:run --spring.profiles.active=supabase
   ```

3. Pre-seeded Supabase accounts for testing with real JWTs:
   - `admin@ma-luxury.com` (password: `password123`, role: `ROLE_ADMIN`)
   - `courier@ma-luxury.com` (password: `password123`, role: `ROLE_COURIER`)
   - `customer@ma-luxury.com` (password: `password123`, role: `ROLE_CUSTOMER`)

---

## 5. Module Implementation Roadmap & Task Distribution

To prevent merge conflicts, each developer or pair should claim an entire package in `backend/src/main/java/com/ma/backend/modules/`.

```
+--------------------------------------------------------------------------------------------------+
|                                  MODULE EXECUTION SEQUENCE                                       |
+--------------------------------------------------------------------------------------------------+
| Stream 1 (Foundation):  modules/catalog  --> modules/cart       --> modules/wishlist             |
| Stream 2 (Transactions):modules/order    --> modules/payment    --> modules/promotion            |
| Stream 3 (Logistics):   modules/address  --> modules/delivery   --> modules/review & cms         |
+--------------------------------------------------------------------------------------------------+
```

---

### Task 1: Catalog Module (`com.ma.backend.modules.catalog`)
* **Tables**: `departments`, `categories`, `subcategories`, `products`, `product_variants`, `product_images`.
* **Key Tasks**:
  1. Create JPA Entities: `Department`, `Category`, `Subcategory`, `Product`, `ProductVariant`, `ProductImage`.
  2. Implement `ProductRepository`:
     - Trigram full-text search query using `pg_trgm`:
       ```java
       @Query(value = "SELECT * FROM products p WHERE p.deleted_at IS NULL AND p.is_active = true " +
                      "AND (p.title % :query OR p.brand % :query) " +
                      "ORDER BY similarity(p.title, :query) DESC", nativeQuery = true)
       Page<Product> searchFuzzy(@Param("query") String query, Pageable pageable);
       ```
     - Pessimistic Locking query for inventory deduction:
       ```java
       @Lock(LockModeType.PESSIMISTIC_WRITE)
       @Query("SELECT pv FROM ProductVariant pv WHERE pv.id = :id")
       Optional<ProductVariant> findByIdForUpdate(@Param("id") UUID id);
       ```
  3. Controllers:
     - Public endpoints: `GET /api/v1/catalog/products`, `GET /api/v1/catalog/products/{id}`, `GET /api/v1/catalog/search`
     - Admin endpoints: `POST /api/v1/admin/products` protected by `@PreAuthorize("hasRole('ADMIN')")`.

---

### Task 2: Cart & Wishlist Modules (`com.ma.backend.modules.cart`, `wishlist`)
* **Tables**: `user_cart_items`, `user_wishlist`.
* **Key Tasks**:
  1. Entities: `UserCartItem`, `UserWishlist`.
  2. In `CartService`:
     - Extract user UUID from JWT `sub` claim (`UUID.fromString(jwt.getSubject())`).
     - Calculate subtotal dynamically by joining with `product_variants`.
     - Flag items where `quantity > stock_quantity`.
  3. Endpoints: `GET /api/v1/cart`, `POST /api/v1/cart/items`, `PUT /api/v1/cart/items/{id}`, `DELETE /api/v1/cart/items/{id}`.

---

### Task 3: Order Module (`com.ma.backend.modules.order`) — *High Concurrency ACID Core*
* **Tables**: `orders`, `order_items`, `order_status_history`.
* **9 Lifecycle States**: `PAYMENT_PENDING` $\rightarrow$ `PAID` $\rightarrow$ `PROCESSING` $\rightarrow$ `READY_FOR_PICKUP` $\rightarrow$ `DISPATCHED` $\rightarrow$ `OUT_FOR_DELIVERY` $\rightarrow$ `DELIVERED` (Exceptions: `CANCELLED`, `REFUNDED`).
* **Pessimistic Inventory Locking Algorithm**:
  ```java
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public OrderResponse createOrder(UUID customerId, CreateOrderRequest request) {
      // 1. Sort variant IDs alphabetically to prevent database deadlocks
      List<OrderItemRequest> sortedItems = request.getItems().stream()
          .sorted(Comparator.comparing(OrderItemRequest::getVariantId))
          .toList();

      for (OrderItemRequest item : sortedItems) {
          ProductVariant variant = variantRepository.findByIdForUpdate(item.getVariantId())
              .orElseThrow(() -> new ResourceNotFoundException("Variant not found"));

          if (variant.getStockQuantity() < item.getQuantity()) {
              throw new ConflictException("Insufficient stock for SKU: " + variant.getSku());
          }
          // Atomic stock deduction
          variant.setStockQuantity(variant.getStockQuantity() - item.getQuantity());
          variantRepository.save(variant);
      }

      // 2. Insert Order (status: PAYMENT_PENDING)
      // 3. Record initial history in order_status_history
  }
  ```

---

### Task 4: Bakong Payment Module (`com.ma.backend.modules.payment`)
* **Tables**: `orders` (`payment_status`, `khqr_string`, `khqr_md5`, `khqr_expires_at`).
* **Key Tasks**:
  1. Dynamic EMVCo KHQR string generation for USD and KHR.
  2. Webhook endpoint: `POST /api/v1/payments/bakong/webhook`:
     - Validates MD5 signature from the bank.
     - Transitions order to `PAID`.
  3. Scheduled restock worker (runs every 5 minutes):
     - Calls database function `SELECT fn_release_expired_khqr_orders();` to restore reserved inventory for orders unpaid after 15 minutes.

---

### Task 5: Delivery & Spatial Geo Tracking (`com.ma.backend.modules.delivery`)
* **Tables**: `courier_profiles`, `delivery_tracking_logs`.
* **Key Tasks**:
  1. Checkpoint persistence endpoint: `POST /api/v1/courier/location-checkpoint`:
     - Receives coordinates from courier device every 30 seconds.
     - Inserts into `delivery_tracking_logs` using PostGIS `ST_SetSRID(ST_MakePoint(lng, lat), 4326)`.
  2. Rate limiting: Enforce a Redis rate limit (maximum 1 checkpoint per 15s per courier) to protect the connection pool.
  3. Delivery completion: `POST /api/v1/courier/orders/{id}/complete` receives the uploaded photo path from Supabase Storage (`delivery-proofs`) and marks order `DELIVERED`.

---

### Task 6: Address, Promotion, Review & CMS Modules
* **`address`**: User delivery addresses with PostGIS Point pins.
* **`promotion`**: Voucher validation (`PERCENTAGE` vs `FIXED_AMOUNT`), max caps, and recording redemptions in `promotion_usages`.
* **`review`**: User product reviews; automatically updates average ratings via `fn_sync_product_rating()`.
* **`cms`**: Dynamic home screen banners (`home_banners`) and global currency exchange rates (`store_settings`).

---

## 6. Security & Authorization Conventions

### 1. Extracting the Authenticated User in Controllers
```java
@GetMapping("/api/v1/cart")
public ResponseEntity<SuccessResponse<CartResponse>> getCart(@AuthenticationPrincipal Jwt jwt) {
    UUID customerId = UUID.fromString(jwt.getSubject());
    // ...
}
```

### 2. Method-Level Role Protection
Our [`SupabaseJwtAuthenticationConverter.java`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/backend/src/main/java/com/ma/backend/security/jwt/SupabaseJwtAuthenticationConverter.java) automatically extracts roles from `app_metadata.roles` with the standard `ROLE_` prefix:
```java
@PreAuthorize("hasRole('ADMIN')")
@PostMapping("/api/v1/admin/products")
public ResponseEntity<SuccessResponse<ProductResponse>> createProduct(...) { ... }

@PreAuthorize("hasAnyRole('COURIER', 'ADMIN')")
@PostMapping("/api/v1/courier/location-checkpoint")
public ResponseEntity<SuccessResponse<Void>> recordCheckpoint(...) { ... }
```

---

## 7. Pre-PR Verification Checklist for Developers

Before opening any Pull Request into `development`:

1. [ ] **Build Verification**:
   ```powershell
   cd backend
   .\mvnw.cmd clean test-compile
   ```
   *Must report `BUILD SUCCESS` with zero compiler warnings.*

2. [ ] **Unit Tests Passed**:
   ```powershell
   .\mvnw.cmd test -Dtest=SupabaseJwtAuthenticationConverterTest
   ```

3. [ ] **Pre-Push Sync with `development`**:
   ```powershell
   git fetch origin development
   git merge origin/development
   ```

4. [ ] **Clean Branch & Remote Push**:
   ```powershell
   git push origin feat/<your-module-name>
   ```

5. [ ] **Open Pull Request**:
   * Base branch: **`development`** (Never `main`).
   * Reviewers assigned and documentation updated.
