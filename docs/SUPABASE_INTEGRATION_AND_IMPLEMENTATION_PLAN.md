> [!NOTE] Historical document
> Early integration blueprint retained for context. Current Spring Boot profile, JWT provisioning, and RLS behavior are documented in [ReadMe.md](../ReadMe.md), [IDENTITY_AND_USER_PROVISIONING.md](IDENTITY_AND_USER_PROVISIONING.md), and [DATABASE_MIGRATION_AND_CONSTRAINT_VERIFICATION.md](DATABASE_MIGRATION_AND_CONSTRAINT_VERIFICATION.md).

# Master Briefing and Step-by-Step Implementation Plan: Supabase & Spring Boot Dual-Power Architecture

**Project**: MA Luxury E-Commerce Platform  
**Target Backend**: Spring Boot 4.1.2 (Java 21 LTS) + Supabase (Auth, Realtime, Storage, PostgreSQL 16 + PostGIS 3.4)  
**Document Version**: 1.0.0 (Production Release)  
**File Path**: `docs/SUPABASE_INTEGRATION_AND_IMPLEMENTATION_PLAN.md`  
**Governing Git Policy**: `contribution.md` (Strict `development` base; `main` branch strictly prohibited)  
**Authoritative Schema**: `docs/DATABASE_CANONICAL_SCHEMA.md`  

---

## Table of Contents
1. [Executive Briefing: The Dual-Power Architecture](#1-executive-briefing-the-dual-power-architecture)
   - 1.1 Architectural Philosophy & System Boundaries
   - 1.2 The Dual-Power Model Division
   - 1.3 Intentionally Bypassed Supabase Capabilities
   - 1.4 High-Level System Architecture & Interaction Flow
2. [Step-by-Step End-to-End Implementation & Coding Roadmap](#2-step-by-step-end-to-end-implementation--coding-roadmap)
   - 2.1 Developer Starting Point & Prerequisites
   - 2.2 Phase 0: Local Infrastructure & Environment Setup
   - 2.3 Phase 1: Authentication & Identity Integration
   - 2.4 Phase 2: Database Schema Ownership & Flyway Migration Authority
   - 2.5 Phase 3: Domain Module Implementation Roadmap (10 Packages)
   - 2.6 Phase 4: Object Storage & Realtime Telemetry Architecture
   - 2.7 Phase 5: Code Defect Remediations & Test Slice Isolation
3. [Architecture & Separation of Concerns (Conflict Prevention)](#3-architecture--separation-of-concerns-conflict-prevention)
   - 3.1 Comprehensive Responsibility Matrix
   - 3.2 Domain-by-Domain Architectural Boundaries
   - 3.3 Strict Development Guardrails: DOs and DON'Ts
4. [Git Workflow & Contribution Guardrails](#4-git-workflow--contribution-guardrails)
   - 4.1 Mandatory Branching Model (`contribution.md` Enforcement)
   - 4.2 Absolute Prohibition on `main` (4.2.1 Automated Git Guardrails)
   - 4.3 Multi-Developer Conflict Prevention Protocols
   - 4.4 Schema Migration Collaboration & Reservation Protocol
5. [Local Execution & Zero-Cost Offline Infrastructure](#5-local-execution--zero-cost-offline-infrastructure)
   - 5.1 Architecture Tiering: Tier 1 (Offline Dev-Basic) vs. Tier 2 (Local Supabase CLI)
   - 5.2 Tier 1: Zero-Cloud Offline Mode (Docker Compose + In-Memory Mock Auth)
   - 5.3 Tier 2: Local Supabase CLI Emulation (Full Realtime, JWKS, Storage, Studio)
   - 5.4 End-to-End Verification & Smoke Test Runbook

---

## 1. Executive Briefing: The Dual-Power Architecture

### 1.1 Architectural Philosophy & System Boundaries
The MA Luxury E-Commerce platform addresses high-stakes luxury retail, flash sales, high-concurrency order placement, and live map courier tracking across Cambodia and Southeast Asia. 

Rather than adopting a complex, operationally expensive distributed microservices architecture or relying solely on a backend-as-a-service (BaaS), the system implements the **Dual-Power Architecture**:
1. **Supabase** acts as the high-throughput, edge-distributed platform handling **Identity (Auth)**, **High-Frequency Real-Time Telemetry (WebSockets)**, and **Global CDN Media Distribution (Object Storage)**.
2. **Spring Boot 4.1.2 (Java 21 LTS)** acts as the **Core Transactional Engine**, orchestrating strict ACID business rules, pessimistic inventory reservation (`SELECT ... FOR UPDATE`), Bakong KHQR dynamic payments, order state machines (9 discrete lifecycle states), and automated catalog search indexing.

This division decouples the two most resource-intensive operations (ephemeral WebSocket connections and authentication handshake traffic) from the relational transactional core, allowing the Spring Boot application and its database connection pool (HikariCP) to focus 100% of compute capacity on guaranteed data consistency.

### 1.2 The Dual-Power Model Division

```
+---------------------------------------------------------------------------------------+
|                                    CLIENT TIER                                        |
|   +---------------------------------------+   +-----------------------------------+   |
|   |  Customer Mobile App (Flutter)        |   |  Web Admin Portal (Angular/React) |   |
|   |  Courier Delivery App (Flutter)       |   |                                   |   |
|   +---------------------------------------+   +-----------------------------------+   |
+-------------------------------------------+-------------------------------------------+
                     |                                       |
    [1. Authenticate / Sign In]              [3. Bearer JWT API Calls (/api/v1/*)]
                     v                                       v
+-------------------------------------------+   +---------------------------------------+
|              SUPABASE CORE                |   |          SPRING BOOT CORE             |
|                                           |   |                                       |
|  * Supabase Auth (GoTrue)                 |   |  * Spring Security OAuth2             |
|    - OIDC / Social / OTP                  |   |    - JWKS Asymmetric Verification     |
|    - Asymmetric RS256/ES256 JWT Issuance  |   |    - Role Extraction (Converter)      |
|                                           |   |                                       |
|  * Supabase Realtime                      |   |  * Transaction Engine (ACID)          |
|    - WebSocket Channels                   |   |    - Pessimistic Locks (FOR UPDATE)   |
|    - 1-3s Courier GPS Streaming           |   |    - 9-State Order Machine            |
|    - Sub-50ms Map Animation               |   |    - Bakong KHQR & MD5 Reconciliation |
|                                           |   |    - 15-min Expired Stock Recovery    |
|  * Supabase Storage                       |   |                                       |
|    - Global CDN Buckets                   |   |  * Flyway Migration Authority         |
|    - catalog-media (Public)               |   |    - Sole Owner of 'public' Schema    |
|    - delivery-proofs (Private)            |   |    - 24 Canonical Tables              |
|                                           |   |    - PostGIS Spatial Queries          |
+-------------------------------------------+   +---------------------------------------+
                     |                                       |
                     +-------------------+-------------------+
                                         |
                                         v
                    +-----------------------------------------+
                    |            POSTGRESQL 16                |
                    |            + POSTGIS 3.4                |
                    |                                         |
                    |  * auth schema (GoTrue managed)         |
                    |  * storage schema (Supabase Storage)    |
                    |  * realtime schema (Realtime Engine)    |
                    |  * public schema (Flyway Managed,       |
                    |    24 e-commerce domain tables)         |
                    +-----------------------------------------+
```

### 1.3 Intentionally Bypassed Supabase Capabilities
To maintain strict data integrity, eliminate distributed state drift, and prevent security loopholes, the following Supabase capabilities are **explicitly bypassed**:

1. **Supabase Edge Functions are Intentionally Bypassed**:
   - *Rationale*: All business computations, price calculations, promotion discount applications, stock locks, and third-party integrations (Bakong KHQR, SMS gateways) are encapsulated exclusively within Spring Boot's modular monolith. Fragmenting business logic across Deno Edge Functions and Spring Boot would create duplicate validation logic, distributed latency, and testing complexity.
2. **Direct Client PostgREST Transactional Mutations are Intentionally Bypassed and Database-Blocked**:
   - *Rationale*: Clients (Flutter and Web) **never** perform direct `INSERT`, `UPDATE`, or `DELETE` queries on transactional tables (`orders`, `order_items`, `products`, `product_variants`, `promotions`, `user_cart_items`) via PostgREST (`https://<project>.supabase.co/rest/v1/*`). Bypassing Spring Boot would circumvent pessimistic locking, fail to record audit history (`order_status_history`), bypass Bakong payment verification, and risk inventory overselling during high-volume sales.
   - *Database Enforcement*: Rather than relying solely on client convention, this restriction is mechanically enforced at the PostgreSQL level via Flyway migration `V1_2__security_and_rls_guardrails.sql`. This migration explicitly revokes `INSERT, UPDATE, DELETE, TRUNCATE` on all public tables and sequences from the `anon` and `authenticated` roles, and enables `ROW LEVEL SECURITY` across all 24 public tables. Direct PostgREST mutations return `403 Forbidden` / `401 Unauthorized`. Spring Boot connects as the table owner (`ma_admin`), possessing `BYPASSRLS` privileges to execute uninterrupted with zero performance penalty.
3. **Cross-Schema Foreign Keys (`public` $\rightarrow$ `auth`) are Intentionally Prohibited**:
   - *Rationale*: In cloud-hosted Supabase, the `auth` schema is owned by the GoTrue engine, while `public` is owned by Spring Boot Flyway migrations. Creating hard DDL foreign keys (`FOREIGN KEY (id) REFERENCES auth.users(id)`) risks deadlocks during Supabase platform upgrades, prevents isolated local offline testing, and couples application DDL to Supabase internal migrations. The **Bridge Pattern** (matching UUID values without DDL foreign keys) is the canonical solution.

### 1.4 High-Level System Architecture & Interaction Flow

```mermaid
sequenceDiagram
    autonumber
    actor Customer as Flutter Customer App
    actor Courier as Flutter Courier App
    participant SupaAuth as Supabase Auth (GoTrue)
    participant SupaRT as Supabase Realtime
    participant SupaStore as Supabase Storage (CDN)
    participant Spring as Spring Boot 4.1.2 Backend
    participant Postgres as PostgreSQL 16 (PostGIS)

    %% Step 1: Authentication
    Note over Customer, SupaAuth: Phase 1: Authentication & Token Issuance
    Customer->>SupaAuth: Sign In (Email/Password or OTP)
    SupaAuth-->>Customer: Return Signed RS256 JWT (Claims: sub, app_metadata, user_metadata)

    %% Step 2: Authenticated API Call
    Note over Customer, Spring: Phase 2: Transactional Core & Pessimistic Lock
    Customer->>Spring: POST /api/v1/checkout/orders (Bearer JWT)
    Spring->>SupaAuth: Verify JWT Signature (Cached JWKS Endpoint)
    Spring->>Spring: Extract UUID & Map Roles (ROLE_CUSTOMER)
    Spring->>Postgres: SELECT * FROM product_variants WHERE id = ? FOR UPDATE
    Spring->>Postgres: Verify Stock, Apply Promo, Insert Order (Status: PAYMENT_PENDING)
    Spring-->>Customer: Return Order Summary & Bakong KHQR String / Payload

    %% Step 3: Payment Confirmation
    Note over Customer, Spring: Phase 3: Payment & State Transition
    Customer->>Spring: Webhook / Callback: Payment Completed (MD5 Validated)
    Spring->>Postgres: Update Order Status -> 'PAID' -> 'DISPATCHED'
    Spring->>SupaRT: Broadcast Event { type: 'ORDER_DISPATCHED', orderId: '123' }
    SupaRT-->>Customer: Push Notification: Order Dispatched!

    %% Step 4: High-Frequency GPS Streaming
    Note over Courier, Customer: Phase 4: Low-Latency Map Telemetry (1-3s)
    Courier->>SupaRT: Join Channel `tracking:order:123`
    Customer->>SupaRT: Join Channel `tracking:order:123`
    loop Every 2-3 Seconds
        Courier->>SupaRT: Broadcast { lat, lng, bearing, speed, accuracy }
        SupaRT-->>Customer: Broadcast Live GPS Coordinates (Sub-50ms)
        Customer->>Customer: Smooth Marker Interpolation & Bearing Glide
    end

    %% Step 5: Durable Checkpoints
    Note over Courier, Postgres: Phase 5: Durable Checkpoint Persistence (Every 30s)
    Courier->>Spring: POST /api/v1/courier/location-checkpoint (Lat, Lng)
    Spring->>Postgres: INSERT INTO delivery_tracking_logs (ST_MakePoint)

    %% Step 6: Delivery Completion & Proof Upload
    Note over Courier, SupaStore: Phase 6: Delivery Proof & Settlement
    Courier->>SupaStore: Upload Photo to bucket `delivery-proofs`
    SupaStore-->>Courier: Return Private Asset Path
    Courier->>Spring: POST /api/v1/courier/orders/123/complete (Asset Path)
    Spring->>Postgres: Update Order Status -> 'DELIVERED'
    Spring-->>Customer: Realtime Broadcast: Delivered!
```

---

## 2. Step-by-Step End-to-End Implementation & Coding Roadmap

### 2.1 Developer Starting Point & Prerequisites

The engineering team begins the implementation from the project root repository `d:\Sv23\Flutter\MA\ecommerce-MA-backend`.

#### System Prerequisites:
1. **Java Development Kit (JDK)**: OpenJDK 21 LTS configured in system PATH (`java -version` returns Java 21).
2. **Container Engine**: Docker Desktop (or Podman) running for local PostgreSQL 16 (PostGIS) and Redis.
3. **Supabase CLI**: Installed locally (`supabase --version` $\ge$ 1.140.0) for local zero-cost cloud emulation.
4. **Git**: Configured with user email and name matching team profile.

#### Starting Git Branch Setup:
In strict compliance with `contribution.md`:
```bash
# 1. Fetch latest changes from remote
git fetch origin

# 2. Checkout the authorized working branch
git checkout development
git pull origin development

# 3. Create the dedicated feature branch
git checkout -b feat/supabase-integration-bootstrap

# 4. Verify branch state
git status
# Output: On branch feat/supabase-integration-bootstrap
```

---

### 2.2 Phase 0: Local Infrastructure & Environment Setup

#### Step 0.1: Local Docker Compose Orchestration
The repository provides `docker-compose.yml` defining PostgreSQL 16 with PostGIS 3.4 and Redis 7. Start the background containers:
```bash
# From repository root:
docker compose up -d postgres redis

# Verify running containers and health checks:
docker compose ps
```
The services exposed:
- **PostgreSQL 16 with PostGIS 3.4**: `localhost:5432` (DB: `ma_ecommerce_db`, User: `ma_admin`, Password: `ma_secret_password_2026`).
- **Redis 7 Alpine**: `localhost:6379`.

#### Step 0.2: Local Supabase CLI Configuration
To enable zero-cost local Supabase testing without cloud subscriptions:
```bash
# Initialize Supabase configuration in repository root (creates supabase/):
supabase init

# Start local Supabase emulation stack:
supabase start
```
Upon successful launch, the CLI outputs deterministic mock keys and endpoints:
- **API Gateway (Kong)**: `http://localhost:54321`
- **Auth (GoTrue) & JWKS**: `http://localhost:54321/auth/v1/.well-known/jwks.json`
- **PostgreSQL Database**: `postgresql://postgres:postgres@localhost:54322/postgres`
- **Studio Dashboard**: `http://localhost:54323`
- **Inbucket (Mock Email)**: `http://localhost:54324`
- **Storage API**: `http://localhost:54321/storage/v1`
- **Realtime Engine**: `ws://localhost:54321/realtime/v1`

#### Step 0.3: Environment Configuration Files
Create the local development environment file `.env` from `.env.example`:
```env
# ==============================================
# ENVIRONMENT PROFILE
# ==============================================
SPRING_PROFILES_ACTIVE=dev

# ==============================================
# LOCAL DOCKER POSTGRESQL (DEFAULT DEV)
# ==============================================
DB_URL=jdbc:postgresql://localhost:5432/ma_ecommerce_db
DB_USERNAME=ma_admin
DB_PASSWORD=ma_secret_password_2026

# ==============================================
# SUPABASE PROJECT CREDENTIALS (LOCAL OR CLOUD)
# ==============================================
SUPABASE_PROJECT_REF=dummy-local-ref
SUPABASE_URL=http://localhost:54321
SUPABASE_ANON_KEY=eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...
SUPABASE_SERVICE_ROLE_KEY=eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...

# JWKS Endpoint for Asymmetric Token Validation:
SUPABASE_JWKS_URI=http://localhost:54321/auth/v1/.well-known/jwks.json

# ==============================================
# SECURITY CONFIGURATION TOGGLE
# ==============================================
# Options: 'dev-basic' (in-memory mock auth) or 'supabase-jwt' (JWKS verification)
APP_SECURITY_MODE=dev-basic
```

---

### 2.3 Phase 1: Authentication & Identity Integration

#### Step 1.1: Supabase JWT Token Structure
Supabase Auth signs user session tokens using asymmetric keys (RS256/ES256). The token contains three crucial claims segments:
1. `sub`: The immutable User UUID generated by Supabase (`auth.users.id`).
2. `app_metadata`: System-level administrative claims set strictly via Supabase Admin API / triggers:
   ```json
   {
     "provider": "email",
     "providers": ["email"],
     "roles": ["ADMIN"]
   }
   ```
3. `user_metadata`: User profile metadata editable by the client:
   ```json
   {
     "full_name": "Sophea Chamnan",
     "phone_number": "+85512345678"
   }
   ```
   *Security Notice*: `user_metadata` is writable by clients via `supabase.auth.updateUser()`. Application authorization roles MUST NEVER be placed in or trusted from `user_metadata`. Authorization roles must reside exclusively in server-managed `app_metadata` (`roles` or `role`), updated only via the Supabase Service Role / Admin API.

#### Step 1.2: Spring Security OAuth2 Resource Server Configuration
In `backend/src/main/resources/application-supabase.properties`:
```properties
# OAuth2 Resource Server JWKS validation endpoint
spring.security.oauth2.resourceserver.jwt.jwk-set-uri=https://${SUPABASE_PROJECT_REF}.supabase.co/auth/v1/.well-known/jwks.json

# Security Profile switch
app.security.mode=supabase-jwt
```
In `backend/src/main/java/com/ma/backend/config/SecurityConfig.java`, Spring Security automatically delegates signature validation to `NimbusJwtDecoder` backed by the JWKS URI, refreshing keys on rotation.

#### Step 1.3: Claim-to-Role Mapping via `SupabaseJwtAuthenticationConverter`
The converter in `com.ma.backend.security.jwt.SupabaseJwtAuthenticationConverter` inspects incoming JWT claims and builds Spring Security `GrantedAuthority` collections:
1. First, inspects `app_metadata.roles` (Array or String) or `app_metadata.role` (server-managed secure claims).
2. Second, deliberately ignores `user_metadata.role` entirely to prevent client-side privilege escalation.
3. Third, if no custom server role claim exists in `app_metadata`, defaults to `ROLE_CUSTOMER`.
4. Sanitizes and prepends `ROLE_` prefix (`ADMIN` $\rightarrow$ `ROLE_ADMIN`).
5. Instantiates `JwtAuthenticationToken(jwt, authorities, jwt.getSubject())`, establishing the Supabase User UUID as the security principal.

Controllers enforce granular RBAC declaratively:
```java
@PreAuthorize("hasRole('ADMIN')")
@PostMapping("/api/v1/admin/products")
public ResponseEntity<SuccessResponse<ProductResponse>> createProduct(...) { ... }

@PreAuthorize("hasAnyRole('COURIER', 'ADMIN')")
@PostMapping("/api/v1/courier/location-checkpoint")
public ResponseEntity<SuccessResponse<Void>> recordCheckpoint(...) { ... }
```

#### Step 1.4: The Identity Bridge Pattern (`auth.users` $\leftrightarrow$ `public.users`)
To preserve database decoupling and avoid cross-schema DDL foreign keys:
- `auth.users` owns authentication credentials, hashed passwords, email verification tokens, and social OAuth provider links.
- `public.users` (defined in `docs/DATABASE_CANONICAL_SCHEMA.md`) owns application profile data:
  ```sql
  CREATE TABLE users (
      id              UUID PRIMARY KEY,                             -- = auth.users.id
      email           VARCHAR(255) UNIQUE NOT NULL,
      full_name       VARCHAR(120),
      phone_number    VARCHAR(30),
      avatar_url      TEXT,
      tier            VARCHAR(30)  NOT NULL DEFAULT 'Member',       -- Member | Gold | VIP
      role            VARCHAR(30)  NOT NULL DEFAULT 'ROLE_CUSTOMER',-- ROLE_CUSTOMER | ROLE_COURIER | ROLE_ADMIN
      is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
      created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
      updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
  );
  ```

#### Step 1.5: Just-In-Time (JIT) User Provisioning Workflow
When a customer registers or signs in via Supabase Auth and makes their first authenticated request to Spring Boot:
1. Spring Boot extracts `UUID.fromString(jwt.getSubject())`.
2. `UserService.getOrCreateProfile(jwt)` queries `public.users` by UUID.
3. If not found, Spring Boot automatically provisions a default customer record in `public.users` using claims from `jwt` (`email`, `full_name`, `avatar_url`), setting `tier = 'Member'` and `role = 'ROLE_CUSTOMER'`.
4. This ensures transactional referential integrity for all future `orders.customer_id` foreign keys without requiring complex asynchronous database triggers between `auth` and `public`.

---

### 2.4 Phase 2: Database Schema Ownership & Migration Authority

#### Step 2.1: Schema Ownership Boundaries
| Schema Name | Owner / Managing Engine | Modification Mechanism | Access Rules |
|---|---|---|---|
| `auth` | Supabase GoTrue | Supabase internal migrations | Read-only to Spring Boot; no DDL alterations allowed. |
| `storage` | Supabase Storage Engine | Supabase CLI / Dashboard | Managed via Supabase Storage API and RLS policies. |
| `realtime` | Supabase Realtime Engine | Supabase publications | Altered via publication scripts (`ALTER PUBLICATION supabase_realtime`). |
| `public` | **Spring Boot (Flyway)** | **Flyway SQL Migrations in `db/migration`** | **Exclusive authority**. Spring Boot owns all 24 application tables. |

#### Step 2.2: Flyway Configuration & Execution
In `backend/src/main/resources/application-supabase.properties`:
```properties
# Flyway Migration Authority
spring.flyway.enabled=true
spring.flyway.baseline-on-migrate=true
spring.flyway.schemas=public
spring.flyway.locations=classpath:db/migration

# Hibernate Safety Validation
spring.jpa.hibernate.ddl-auto=validate
spring.jpa.open-in-view=false
```
Setting `ddl-auto=validate` guarantees that Hibernate will **never** attempt to execute automatic `ALTER` or `CREATE` table statements. If a developer alters a Java `@Entity` without providing a corresponding Flyway migration script, the application immediately aborts startup with a `SchemaManagementException`.

#### Step 2.3: Sequential Migration Numbering Convention
Existing migrations in `backend/src/main/resources/db/migration/`:
- `V1__initial_schema.sql`: Extensions (`uuid-ossp`, `postgis`, `pg_trgm`), `order_status_enum`, base tables (20 tables), initial taxonomy.
- `V1_1__database_audit_fixes.sql`: Soft-delete columns (`is_active`, `deleted_at`), `store_settings`, `api_keys`, `webhook_subscriptions`, promotion caps (4 tables; 24 total), and Bakong restock function.
- `V1_2__security_and_rls_guardrails.sql`: Revokes direct mutation access (`INSERT, UPDATE, DELETE, TRUNCATE`) from Supabase roles `anon` and `authenticated`, and enables `ROW LEVEL SECURITY` across all 24 public tables.

**Strict Rule**: Every subsequent migration MUST follow standard Flyway format:
`V1_3__<descriptive_snake_case_title>.sql`, followed by `V1_4__...`, `V2_0__...`. Timestamp-based naming (`YYYYMMDD...`) is prohibited in Spring Boot Flyway migrations.

#### Step 2.4: PostgREST Security & RLS Guardrails (`V1_2`)
To guarantee that untrusted clients cannot bypass Spring Boot business logic using PostgREST endpoints, migration `V1_2__security_and_rls_guardrails.sql` implements the database-level security barrier:
1. **Mutation Revocation via Safe DO Block**:
   ```sql
   DO $$
   BEGIN
       IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
           REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON ALL TABLES IN SCHEMA public FROM anon;
           REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM anon;
           ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLES FROM anon;
           ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON SEQUENCES FROM anon;
       END IF;
       IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
           REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON ALL TABLES IN SCHEMA public FROM authenticated;
           REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM authenticated;
           ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLES FROM authenticated;
           ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON SEQUENCES FROM authenticated;
       END IF;
   END $$;
   ```
2. **Row Level Security Across 24 Public Tables**:
   Enables RLS on all canonical public tables (`ALTER TABLE <table_name> ENABLE ROW LEVEL SECURITY;`) without permissive public mutation policies. Direct PostgREST mutations fail with `403 Forbidden`.
3. **Table Owner Bypass**:
   Spring Boot connects as the database/table owner (`ma_admin` or `postgres`), which automatically possesses the PostgreSQL `BYPASSRLS` attribute. Spring Boot transactions execute with 100% full access and zero query latency penalty.

---

### 2.5 Phase 3: Domain Module Implementation Roadmap (10 Packages)

All 10 packages in `backend/src/main/java/com/ma/backend/modules/` are currently empty skeletons containing only `package-info.java`. They must be implemented in the following dependency order:

```
[Phase 3A: Catalog & Products] ---> [Phase 3B: Cart & Wishlist] ---> [Phase 3C: Order & Checkout]
                                                                                |
[Phase 3F: CMS & Settings]     <--- [Phase 3E: Delivery & Geo]  <--- [Phase 3D: Bakong Payment]
```

#### Step 3.1: Module 1 — `catalog` (Foundation Domain)
- **Tables Mapped**: `departments`, `categories`, `subcategories`, `products`, `product_variants`, `product_images`.
- **Entities to Create**:
  - `Department.java`, `Category.java`, `Subcategory.java`.
  - `Product.java` (includes `deletedAt`, `isActive`, trigram search vectors, average rating).
  - `ProductVariant.java` (SKU, color, size, price, stock quantity, pessimistic lock target).
  - `ProductImage.java` (stores Supabase CDN URLs from `catalog-media`).
- **Repositories**:
  - `ProductRepository.java`: Custom native query using `pg_trgm` similarity search:
    ```java
    @Query(value = "SELECT * FROM products p WHERE p.deleted_at IS NULL AND p.is_active = true " +
                   "AND (p.name % :search OR p.description % :search) " +
                   "ORDER BY similarity(p.name, :search) DESC", nativeQuery = true)
    Page<Product> searchProductsFuzzy(@Param("search") String search, Pageable pageable);
    ```
  - `ProductVariantRepository.java`: Pessimistic locking query:
    ```java
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pv FROM ProductVariant pv WHERE pv.id = :id")
    Optional<ProductVariant> findByIdForUpdate(@Param("id") UUID id);
    ```
- **Service & Controllers**:
  - `CatalogService.java`, `CatalogController.java` (`/api/v1/catalog/**` public read).
  - `AdminCatalogController.java` (`/api/v1/admin/products/**` with `@PreAuthorize("hasRole('ADMIN')")`).

#### Step 3.2: Module 2 — `cart` & Module 10 — `wishlist`
- **Tables Mapped**: `user_cart_items`, `user_wishlist`.
- **Entities to Create**: `UserCartItem.java`, `UserWishlist.java`.
- **Key Logic**: Cart items store `user_id` (matching Supabase JWT `sub`), `variant_id`, and `quantity`. When viewing the cart, the service joins with `product_variants` to calculate real-time subtotal, flagging variants where `quantity > stock_quantity`.
- **Controllers**: `/api/v1/cart/**`, `/api/v1/wishlist/**`.

#### Step 3.3: Module 3 — `order` (State Machine & ACID Engine)
- **Tables Mapped**: `orders`, `order_items`, `order_status_history`.
- **Entities to Create**: `Order.java`, `OrderItem.java`, `OrderStatusHistory.java`.
- **9 Discrete Lifecycle States**:
  `PAYMENT_PENDING` $\rightarrow$ `PAID` $\rightarrow$ `PROCESSING` $\rightarrow$ `READY_FOR_PICKUP` $\rightarrow$ `DISPATCHED` $\rightarrow$ `OUT_FOR_DELIVERY` $\rightarrow$ `DELIVERED`.  
  *Terminal Exception States*: `CANCELLED`, `REFUNDED`.
- **Critical Concurrency Algorithm (Pessimistic Inventory Lock)**:
  ```java
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public OrderResponse createOrder(UUID customerId, CreateOrderRequest request) {
      // 1. Sort variant IDs to prevent database deadlocks
      List<UUID> variantIds = request.getItems().stream()
          .map(OrderItemRequest::getVariantId)
          .sorted()
          .toList();

      // 2. Acquire row locks in sorted order
      for (OrderItemRequest item : request.getItems()) {
          ProductVariant variant = variantRepository.findByIdForUpdate(item.getVariantId())
              .orElseThrow(() -> new ResourceNotFoundException("Variant not found"));
          
          if (variant.getStockQuantity() < item.getQuantity()) {
              throw new ConflictException("Insufficient stock for SKU: " + variant.getSku());
          }
          // Deduct inventory
          variant.setStockQuantity(variant.getStockQuantity() - item.getQuantity());
          variantRepository.save(variant);
      }

      // 3. Persist Order entity with status PAYMENT_PENDING
      // 4. Record initial entry in order_status_history
      // 5. Generate Bakong KHQR dynamic payload
  }
  ```

#### Step 3.4: Module 4 — `payment` (Bakong KHQR Engine)
- **Tables Mapped**: `orders.payment_status`, `orders.payment_method`, `orders.khqr_md5`.
- **Services to Create**:
  - `BakongKhqrService.java`: Generates EMVCo-compliant KHQR dynamic payment strings containing the merchant Bakong ID, amount in USD/KHR, and order reference.
  - `BakongWebhookService.java`: Receives bank payment notifications, validates HMAC/MD5 checksum against the order, transitions status to `PAID`, and broadcasts event via Supabase Realtime.
  - Scheduled restock worker: Calls PostgreSQL function `fn_release_expired_khqr_orders()` every 5 minutes to restore reserved inventory for orders unpaid after 15 minutes.

#### Step 3.5: Module 5 — `delivery` & Module 6 — `address` (PostGIS Telemetry)
- **Tables Mapped**: `courier_profiles`, `delivery_tracking_logs`, `user_addresses`, `warehouses`.
- **Entities to Create**:
  - `CourierProfile.java` (`vehicle_type`, `is_active`, `current_location` as PostGIS `Point`).
  - `DeliveryTrackingLog.java` (`location` as PostGIS `Point`, `speed_kmh`, `bearing`, `recorded_at`).
  - `UserAddress.java` (`delivery_location` as PostGIS `Point`, `street_address`, `city`).
- **Spatial Logic**:
  - Checkpoint persistence endpoint: `POST /api/v1/courier/location-checkpoint` accepts coordinates every 30 seconds from courier mobile devices, inserting records using `ST_SetSRID(ST_MakePoint(lng, lat), 4326)`.
  - Store-to-customer distance calculations using `ST_Distance(store.location, address.location)`.

#### Step 3.6: Module 7 — `promotion`, Module 8 — `review`, Module 9 — `cms`
- **Promotion**: Validates voucher codes against `promotions` and records redemption caps in `promotion_usages`.
- **Review**: Persists `product_reviews`, triggering database function `fn_sync_product_rating()` to update product average rating and review counts.
- **CMS**: Provides endpoints for `home_banners` and global `store_settings`.

---

### 2.6 Phase 4: Object Storage & Realtime Telemetry Architecture

#### Step 4.1: Storage Buckets & CDN Distribution
Supabase Storage hosts all multimedia assets, relieving Spring Boot from serving binary files:
1. `catalog-media` (Public Bucket):
   - Stores product gallery images, variant thumbnails, category banners.
   - Public access: **Enabled**.
   - Assets served directly over Supabase Global CDN: `https://<ref>.supabase.co/storage/v1/object/public/catalog-media/products/...`
2. `delivery-proofs` (Private Bucket):
   - Stores courier delivery confirmation photos and recipient signatures.
   - Public access: **Disabled**.
   - Accessed via time-limited signed URLs (e.g., valid for 60 seconds) generated by Spring Boot for authorized users (`ROLE_ADMIN` or order owner).

#### Step 4.2: Direct Client Upload Workflow
To eliminate large multipart byte streaming through the Spring Boot application server:
1. Web Admin Portal or Courier Mobile App uploads binary images directly to Supabase Storage using the Supabase Client SDK (`supabase.storage.from('catalog-media').upload(...)`).
2. Supabase Storage validates RLS policies on `storage.objects`.
3. Client receives the public URL or relative path and sends this string to Spring Boot REST endpoints (`POST /api/v1/admin/products/{id}/images` or `POST /api/v1/courier/orders/{id}/complete`).
4. Spring Boot validates permissions and stores the URL reference in PostgreSQL.

#### Step 4.3: Realtime WebSockets Protocol & Private Channel Authorization
- **Channel Naming**: `tracking:order:${orderId}` (configured with `private: true`).
- **Private Channel Authorization via PostgreSQL RLS on `realtime.messages`**:
  To prevent unauthorized eavesdropping on customer delivery locations and prohibit coordinate spoofing by malicious clients, Supabase Realtime Private Channels enforce PostgreSQL RLS policies directly on the `realtime.messages` table:
  ```sql
  -- Realtime Message Subscription Authorization Policy:
  -- Only the order's customer, assigned courier, or platform administrator can subscribe.
  CREATE POLICY "Allow courier and customer to listen to tracking channel"
  ON realtime.messages
  FOR SELECT
  TO authenticated
  USING (
      EXISTS (
          SELECT 1 FROM orders o
          WHERE o.id::text = (string_to_array(realtime.topic(), ':'))[3]
            AND (o.customer_id = auth.uid() OR o.courier_id = auth.uid())
      )
      OR (auth.jwt() -> 'app_metadata' -> 'roles') ? 'ADMIN'
  );

  -- Realtime Message Broadcast Authorization Policy:
  -- Only the designated courier assigned to the order (or admin) can broadcast coordinates.
  CREATE POLICY "Allow assigned courier to broadcast GPS to tracking channel"
  ON realtime.messages
  FOR INSERT
  TO authenticated
  WITH CHECK (
      EXISTS (
          SELECT 1 FROM orders o
          WHERE o.id::text = (string_to_array(realtime.topic(), ':'))[3]
            AND o.courier_id = auth.uid()
      )
      OR (auth.jwt() -> 'app_metadata' -> 'roles') ? 'ADMIN'
  );
  ```

- **Courier Broadcast Payload**:
  ```json
  {
    "orderId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
    "courierId": "7d9b9a22-3849-491a-912a-89a194bcba12",
    "latitude": 11.556421,
    "longitude": 104.928214,
    "bearing": 142.5,
    "speed": 24.8,
    "accuracy": 4.2,
    "timestamp": 1730709000120
  }
  ```
- **Flutter Customer Handling**:
  Customer app listens to the channel, filters out readings with `accuracy > 25.0` meters, and feeds coordinates into an `AnimationController` utilizing spherical linear interpolation (`lerp`) to glide the vehicle icon smoothly along the street.

- **Spring Boot Checkpoint Persistence & Redis Rate-Limiting**:
  Couriers submit durable checkpoints to Spring Boot every 30 seconds via `POST /api/v1/courier/location-checkpoint`. This decouples high-frequency display (1–3s) from persistent database storage (30s), protecting HikariCP connection pools.
  
  To strictly prevent client flooding, rogue devices, or network retries from saturating the Spring Boot HikariCP pool (default: 10 connections), the checkpoint endpoint incorporates Redis-backed rate limiting and strict coordinate validation:
  1. **Redis Rate Limit Enforcement**:
     - **Key**: `rate_limit:checkpoint:${courierId}`
     - **Limit**: Maximum 1 checkpoint request per 15 seconds per courier (or 4 per minute).
     - **Breach Response**: HTTP `429 Too Many Requests` with header `Retry-After: 15`.
     - **Protection Guarantee**: Terminates excessive requests at the Spring Boot filter/controller layer before acquiring any database connection or executing JDBC operations.
  2. **Coordinate & State Validation**:
     - Latitude must strictly be within `[-90.0, 90.0]` and longitude within `[-180.0, 180.0]`.
     - Checkpoints are accepted only for orders in active transit (`DISPATCHED` or `OUT_FOR_DELIVERY`).
     - Persistent spatial insertion: `INSERT INTO delivery_tracking_logs (order_id, courier_id, location, speed_kmh, bearing, recorded_at) VALUES (?, ?, ST_SetSRID(ST_MakePoint(?, ?), 4326), ?, ?, NOW())`.

---

### 2.7 Phase 5: Code Defect Remediations & Test Slice Isolation

#### Defect 1: `CorsConfig.java` Property Syntax Error
- **Location**: `backend/src/main/java/com/ma/backend/config/CorsConfig.java`, line 15.
- **Defect**: `@Value("$app.cors.allowed-origins")` missing `{}` braces.
- **Impact**: Spring Boot evaluates `"$app.cors.allowed-origins"` as a literal string rather than resolving the property from `application.properties`. CORS headers fail for configured web ports (`localhost:5173`, `localhost:3000`).
- **Remediation**:
  ```java
  // Corrected:
  @Value("${app.cors.allowed-origins}")
  private List<String> allowedOrigins;
  ```

#### Defect 2: `OpenApiConfig.java` Leading Whitespace Mismatch
- **Location**: `backend/src/main/java/com/ma/backend/config/OpenApiConfig.java`, line 24.
- **Defect**: `.addSecuritySchemes(" basicAuth", ...)` contains an unwanted leading space, whereas line 28 requests `"basicAuth"`.
- **Impact**: OpenAPI schema generation generates mismatched security schemes, preventing basic authentication in the Scalar API interactive dashboard (`/scalar`).
- **Remediation**:
  ```java
  // Corrected:
  .components(new Components()
          .addSecuritySchemes("basicAuth", new SecurityScheme()
                  .type(SecurityScheme.Type.HTTP)
                  .scheme("basic")))
  ```

#### Defect 3: Unit Test Slice Isolation for `BackendApplicationTests`
- **Location**: `backend/src/test/java/com/ma/backend/BackendApplicationTests.java`.
- **Defect**: Default `@SpringBootTest` attempts to connect to a live PostgreSQL database on port 5432 to execute Flyway migrations. If the local Docker container is stopped, `mvnw test` fails with `PSQLException: Connection refused`.
- **Remediation**: Configure a dedicated test application profile (`src/test/resources/application-test.properties`) or disable Flyway during basic context loading tests:
  ```java
  @SpringBootTest(properties = {
      "spring.flyway.enabled=false",
      "spring.jpa.hibernate.ddl-auto=none"
  })
  class BackendApplicationTests {
      @Test
      void contextLoads() {}
  }
  ```

---

## 3. Architecture & Separation of Concerns (Conflict Prevention)

### 3.1 Comprehensive Responsibility Matrix

| Architectural Domain | Supabase Ownership | Spring Boot Ownership | Separation & Conflict Prevention Guardrail |
|---|---|---|---|
| **Identity & Credentials** | GoTrue engine, password hashing, social OIDC (Google, Apple), passwordless OTP, RS256 JWT generation. | Validates JWT signatures via JWKS URI; extracts roles; maps claims to `GrantedAuthority`. | Spring Boot NEVER stores passwords, handles sign-up hashing, or refreshes tokens. |
| **User Profile & State** | `auth.users` in `auth` schema (email, phone, auth provider metadata). | `public.users` in `public` schema (loyalty tiers, active flags, full name, addresses). | Connected via **Bridge Pattern** (`public.users.id` = `auth.users.id`). Zero cross-schema foreign keys. |
| **Database DDL & Schemas** | Manages `auth`, `storage`, and `realtime` schemas. | **Sole authority** over `public` schema (24 tables) via Flyway migrations. | Supabase CLI/Studio MUST NEVER execute DDL against `public`. Hibernate set to `ddl-auto=validate`. |
| **Row Level Security (RLS)** | Storage RLS on `storage.objects` (`catalog-media`, `delivery-proofs`); Private channel RLS on `realtime.messages`. | Application-level RBAC via Spring Security method annotations (`@PreAuthorize`). | Table-level RLS and `REVOKE` protect `public` from PostgREST mutations. Spring Boot table owner credentials (`ma_admin`/`postgres`) possess `BYPASSRLS`, executing with zero overhead. |
| **Catalog & Search** | Global CDN caching for image assets. | Canonical product CRUD, category hierarchy, PostgreSQL trigram (`pg_trgm`) fuzzy search. | Clients NEVER write catalog records via Supabase. All catalog mutations route through `/api/v1/admin/catalog`. |
| **Inventory & Concurrency** | None. | Pessimistic locking (`SELECT ... FOR UPDATE`), atomic inventory reservation during checkout. | Prevents overselling during flash sales. Direct PostgREST table writes are strictly prohibited. |
| **Order State Machine** | Realtime payment notification broadcast. | 9-state machine transitions, ACID boundary, order history audit trail logging. | All order mutations route through Spring Boot. Clients cannot change status via PostgREST. |
| **Bakong KHQR Payments** | None. | EMVCo KHQR generation, MD5 signature validation, payment webhooks, 15-min auto-cancel restock. | Payment logic is 100% encapsulated in Spring Boot. |
| **Object Storage (Media)** | S3 CDN storage buckets (`catalog-media`, `delivery-proofs`). | Validates business metadata; stores CDN URLs in database; issues short-lived signed URLs. | Clients upload binary media directly to Supabase Storage; Spring Boot only handles URL strings. |
| **Live Map Telemetry** | WebSocket broadcast channels `tracking:order:${orderId}` for sub-second courier GPS streaming. | Checkpoint persistence every 30s into `delivery_tracking_logs` via PostGIS `ST_MakePoint`. | Couriers stream ephemeral GPS to Supabase Realtime to keep Spring Boot database threads free. |

---

### 3.2 Domain-by-Domain Architectural Boundaries

#### 1. Identity & Profile Separation
- **Supabase**: Handles the authentication boundary. Stores email, hashed password, provider tokens, and session refresh tokens.
- **Spring Boot**: Handles authorization and domain identity. When a request arrives, Spring Boot treats the token as an external assertion of identity. Profile data (loyalty tier, addresses, order history) resides in `public.users`.
- **Guardrail**: If user metadata (e.g. phone number) changes, the client updates Supabase Auth, and the Spring Boot `UserService` reconciles the profile record. Application authorization roles are managed exclusively in `app_metadata` by administrators and never extracted from client-writable `user_metadata`.

#### 2. Relational Schema Isolation
- **Supabase**: Operates within the `auth`, `storage`, and `realtime` schemas.
- **Spring Boot**: Exclusively controls `public`. Flyway configuration includes `spring.flyway.schemas=public` to guarantee Flyway never touches Supabase system schemas.
- **Guardrail**: No team member may use the Supabase Dashboard SQL Editor to execute `CREATE TABLE` or `ALTER TABLE` in `public`. All schema modifications must exist as versioned SQL scripts in `backend/src/main/resources/db/migration/`.

#### 3. Transactional Integrity vs. PostgREST
- **Supabase PostgREST**: While Supabase automatically exposes PostgreSQL tables over REST (`/rest/v1/*`), direct mutations (`INSERT`, `UPDATE`, `DELETE`, `TRUNCATE`) are mechanically blocked by database migration `V1_2__security_and_rls_guardrails.sql`, which revokes mutation privileges from `anon` and `authenticated` and enables `ROW LEVEL SECURITY` across all 24 public tables.
- **Spring Boot**: Every order placement, payment update, and inventory deduction MUST execute through a Spring Boot `@Transactional` service method.
- **Guardrail**: Client applications (Flutter and Angular) must never point their data repositories to Supabase PostgREST for business mutations.

---

### 3.3 Strict Development Guardrails: DOs and DON'Ts

```
+---------------------------------------------------------------------------------------------------+
|                                      ARCHITECTURAL GUARDRAILS                                     |
+-----------------------------------------------------------------+---------------------------------+
|                               DO                                |             DO NOT              |
+-----------------------------------------------------------------+---------------------------------+
| DO use Supabase Auth for client login and token issuance.       | DO NOT store passwords in Java. |
| DO validate tokens in Spring Boot using the JWKS endpoint.      | DO NOT use shared HMAC secrets. |
| DO manage roles exclusively via Supabase Admin / app_metadata.  | DO NOT trust role from user_meta|
| DO use Flyway for all relational schema changes in 'public'.    | DO NOT edit schemas in Studio.  |
| DO enable table RLS and REVOKE mutations from anon/authenticated| DO NOT allow direct PostgREST wr|
| DO use pessimistic row locks for inventory stock deductions.    | DO NOT mutate stock via BaaS.   |
| DO stream live courier GPS over Supabase Realtime WebSockets.   | DO NOT poll Spring Boot at 1Hz. |
| DO persist PostGIS tracking checkpoints every 30 seconds.       | DO NOT drop durable GPS logs.   |
| DO upload images directly from clients to Supabase Storage.     | DO NOT stream files via Java.   |
| DO isolate Spring Boot code in 'backend/' & Supabase in 'supabase/'. | DO NOT mix code directories.    |
+-----------------------------------------------------------------+---------------------------------+
```

---

## 4. Git Workflow & Contribution Guardrails

### 4.1 Mandatory Branching Model (`contribution.md` Enforcement)

In accordance with the repository's governing policy (`contribution.md`):
1. **Working Branch**: **`development`** is the active working branch of the project.
2. **Authorized Base Branch**: All feature branches, bug fixes, refactoring branches, and documentation branches must branch directly from `origin/development`.
3. **Pull Request Target**: All Pull Requests must target **`development`**.

#### Standard Branch Lifecycle:
```
origin/development
        |
        +---> git checkout -b feat/catalog-search
                    |
              (Implement Code & Tests)
                    |
              (Verify Compilation: .\mvnw.cmd test-compile)
              (Verify Migrations: .\mvnw.cmd test -Dtest=BackendApplicationTests)
                    |
              git commit -m "feat(catalog): implement trigram fuzzy search"
                    |
              git fetch origin development
              git merge origin/development (Resolve any local conflicts)
                    |
              git push -u origin feat/catalog-search
                    |
              (Open Pull Request targeting 'development')
                    |
              (Review & Merge into development)
```

#### Branch Naming Prefixes:
- `feat/<feature-name>`: New business or infrastructure features.
- `fix/<bug-name>`: Bug fixes and defect remediations.
- `refactor/<scope>`: Code refactoring without behavioral change.
- `docs/<scope>`: Architectural or operational documentation updates.
- `test/<scope>`: Test additions or testing framework improvements.
- `chore/<scope>`: Build configuration, dependencies, or maintenance.

---

### 4.2 Absolute Prohibition on `main`

The repository policy in `contribution.md` lines 21–35 defines strict, unconditional restrictions on the `main` branch. Every engineer and automated agent **MUST NOT**:
- ❌ **NEVER** checkout `main`.
- ❌ **NEVER** pull from `main`.
- ❌ **NEVER** merge into `main`.
- ❌ **NEVER** push to `main`.
- ❌ **NEVER** open a Pull Request targeting `main`.
- ❌ **NEVER** rebase, reset, or modify `main`.
- ❌ **NEVER** use `main` as a fallback base branch.

*Compliance Enforcement*: Any Git command referencing `main` will be rejected immediately by automated CI checks and project maintainers.

#### 4.2.1 Automated Git Guardrails: Local Hooks and CI Protection
To guarantee mechanical compliance with `contribution.md` and eliminate human error:
1. **Local Pre-Push Hook (`.githooks/pre-push`)**:
   A version-controlled POSIX hook intercepts any push attempt where the remote reference or current branch is `main`, terminating the push with a non-zero exit code and remediation instructions.
   All developers must activate version-controlled hooks upon repository setup:
   ```bash
   git config core.hooksPath .githooks
   ```
2. **CI Remote Workflow (`.github/workflows/branch-protection.yml`)**:
   A GitHub Actions workflow triggers on any push or pull request targeting `main`. The job executes `exit 1` immediately, hard-failing the pull request and preventing merging into `main` at the repository host level.

---

### 4.3 Multi-Developer Conflict Prevention Protocols

To prevent merge conflicts and team friction across parallel feature streams:

#### Protocol 1: Subsystem Directory Isolation
- **Spring Boot Subsystem**: All Java source code, Maven configurations, Spring properties, and Flyway migration scripts reside exclusively within `backend/`.
- **Supabase CLI Subsystem**: All Supabase CLI configurations, storage bucket manifests, and seed data reside in the root directory `supabase/` (e.g. `supabase/config.toml`, `supabase/seed.sql`).
- **Client Configuration Subsystem**: Flutter mobile app files and Web Admin Portal files reside in their own external repositories, consuming Spring Boot REST APIs and Supabase SDKs via parameterized configuration.

#### Protocol 2: Configuration Parameterization
Developers must **never hardcode** project credentials, local IP addresses, or secrets into versioned files:
- All environment variables are parameterized in `application.properties` with fallback defaults (e.g. `${DB_PORT:5432}`).
- Local overrides are placed in `.env`, which is ignored by `.gitignore`.

#### Protocol 3: Pre-PR Synchronization Discipline
Before submitting any Pull Request:
```bash
# 1. Fetch remote development changes
git fetch origin development

# 2. Merge latest development into your feature branch
git merge origin/development

# 3. Compile Java sources and execute unit tests locally
cd backend
.\mvnw.cmd test-compile
.\mvnw.cmd test -Dtest=SupabaseJwtAuthenticationConverterTest

# 4. Verify database migrations against clean schema
.\mvnw.cmd test -Dtest=BackendApplicationTests
```
Any merge conflict must be resolved and tested on the developer's local feature branch before pushing.

---

### 4.4 Schema Migration Collaboration & Reservation Protocol

When multiple developers author database migrations simultaneously:

#### Protocol 1: Flyway Single Source of Truth
The PostgreSQL relational schema is exclusively managed by Flyway scripts in `backend/src/main/resources/db/migration/`.

#### Protocol 2: Sequential Versioning Format
- Existing migrations:
  - `V1__initial_schema.sql` (20 base tables)
  - `V1_1__database_audit_fixes.sql` (4 audit tables; 24 total)
  - `V1_2__security_and_rls_guardrails.sql` (PostgREST mutation revoke & RLS across all 24 tables)
- Next available sequences:
  - `V1_3__<feature_description>.sql`
  - `V1_4__<feature_description>.sql`

#### Protocol 3: Migration Version Collision Resolution & Local Checksum Recovery
When parallel branches author migrations simultaneously (e.g. Developer A writes `V1_3__catalog_indexes.sql` on `feat/catalog` and Developer B writes `V1_3__courier_fields.sql` on `feat/courier`):
1. Whichever Pull Request merges into `development` first claims version `V1_3`.
2. The second developer synchronizes with `development` (`git fetch && git merge origin/development`).
3. The second developer renames their local migration script to `V1_4__courier_fields.sql`.

##### Critical Flyway Checksum Mismatch Recovery
If the second developer already ran their feature locally under version `1.3`, Flyway recorded version `1.3` with the checksum of the old courier script in the local `flyway_schema_history` table. Upon renumbering, Flyway crashes on next startup with:
`FlywayValidateException: Validate failed: Migration checksum mismatch for migration version 1.3`.

**Actionable Developer Recovery Procedures**:
- **Procedure A: Clean Database Volume Reset (Standard for Containerized Dev)**:
  ```bash
  # Tear down existing PostgreSQL container and wipe its named volume
  docker compose down -v
  # Re-launch clean PostgreSQL container
  docker compose up -d postgres
  # Restart Spring Boot to apply all migrations in clean sequence
  cd backend
  .\mvnw.cmd spring-boot:run
  ```
- **Procedure B: In-Place Schema History Correction (Preserving Local Data)**:
  ```bash
  # Connect to PostgreSQL via psql
  docker compose exec postgres psql -U ma_admin -d ma_ecommerce_db
  # Remove the conflicting version entry from history
  DELETE FROM flyway_schema_history WHERE version = '1.3';
  \q
  # On next startup, Flyway applies Developer A's V1_3 and Developer B's V1_4 cleanly
  ```
- **Procedure C: Version Reservation Protocol**:
  To eliminate collisions before they occur, developers reserve the next sequential version number in `docs/MIGRATION_REGISTRY.md` or announce it in the development team channel prior to authoring DDL.

##### Migration Validation Requirement
Developers must never rely on `mvnw test-compile` to validate migrations, as `test-compile` only runs the Java compiler and does not parse SQL or execute Flyway validation. Database migrations must be verified against a clean PostgreSQL instance before opening a Pull Request:
```bash
cd backend
.\mvnw.cmd test -Dtest=BackendApplicationTests
```

---

## 5. Local Execution & Zero-Cost Offline Infrastructure

### 5.1 Architecture Tiering: Tier 1 vs. Tier 2

```
+---------------------------------------------------------------------------------------+
|                               LOCAL DEVELOPMENT TIERS                                 |
+---------------------------------------------------+-----------------------------------+
|      TIER 1: ZERO-CLOUD OFFLINE DEV-BASIC         |  TIER 2: LOCAL SUPABASE CLI STACK |
+---------------------------------------------------+-----------------------------------+
| * $0.00 Cost, 100% Offline (No Internet Needed)   | * $0.00 Cost, 100% Offline        |
| * Docker Compose: PostGIS (5432) + Redis (6379)   | * Docker Supabase CLI Stack       |
| * Spring Security: dev-basic (In-Memory Auth)     | * Real GoTrue Auth & JWKS Endpoint|
| * In-memory Mock Users: admin, customer, staff    | * Local Supabase Storage S3 CDN   |
| * Rapid unit testing, domain entity scaffolding   | * Local Realtime WebSocket Engine |
| * Scalar OpenAPI interactive UI (/scalar)         | * Local Studio Web GUI (54323)    |
+---------------------------------------------------+-----------------------------------+
```

---

### 5.2 Tier 1: Zero-Cloud Offline Mode (Docker Compose + In-Memory Mock Auth)

This mode allows any backend developer to build, run, and test the entire Spring Boot domain layer without requiring Supabase cloud credentials or an active internet connection.

#### Step 1: Start Docker Infrastructure
```bash
# In repository root:
docker compose up -d postgres redis
```

#### Step 2: Configure Application Profile
Ensure `backend/src/main/resources/application.properties` has:
```properties
app.security.mode=dev-basic
spring.datasource.url=jdbc:postgresql://localhost:5432/ma_ecommerce_db
spring.datasource.username=ma_admin
spring.datasource.password=ma_secret_password_2026
```

#### Step 3: Run the Application
```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

#### In-Memory Mock User Credentials (`DevUserConfig.java`):
| Username | Password | Assigned Authority | Intended Persona |
|---|---|---|---|
| `admin` | `admin123` | `ROLE_ADMIN` | Store Operations & Inventory Manager |
| `customer` | `customer123` | `ROLE_CUSTOMER` | Mobile Shopper |
| `staff` | `staff123` | `ROLE_STAFF` | Warehouse Order Picker |

#### Testing with HTTP Basic Auth (cURL):
```bash
# 1. Access Public Health Endpoint (No Auth Required)
curl -i http://localhost:8080/actuator/health

# 2. Access Scalar API Documentation
curl -i http://localhost:8080/scalar

# 3. Test Admin Endpoint using Basic Auth
curl -i -u admin:admin123 http://localhost:8080/api/v1/admin/store-settings

# 4. Test Customer Endpoint using Basic Auth
curl -i -u customer:customer123 http://localhost:8080/api/v1/cart
```

---

### 5.3 Tier 2: Local Supabase CLI Emulation (Full Realtime, JWKS, Storage, Studio)

This mode runs the complete Supabase stack locally inside Docker, issuing real RS256 JWT tokens and providing local WebSocket broadcast and S3 storage without any cloud account.

#### Step 1: Start Supabase Local Stack
```bash
# In repository root:
supabase start
```

#### Step 2: Configure Spring Boot for Local Supabase
Set the following properties in `.env` or pass as JVM parameters:
```properties
# Enable OAuth2 JWT Resource Server Mode
app.security.mode=supabase-jwt

# Point JWKS URI to Local GoTrue Auth Gateway
spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:54321/auth/v1/.well-known/jwks.json

# Connect Spring Boot to Local Supabase PostgreSQL
spring.datasource.url=jdbc:postgresql://localhost:54322/postgres
spring.datasource.username=postgres
spring.datasource.password=postgres
```

#### Step 3: Start Spring Boot
```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

#### Step 4: Issue a Local Test JWT Token
Generate a test user and obtain a real signed RS256 JWT token from local GoTrue:
```bash
# Sign up a local customer user:
curl -i -X POST http://localhost:54321/auth/v1/signup \
  -H "apikey: <LOCAL_ANON_KEY>" \
  -H "Content-Type: application/json" \
  -d '{"email": "customer@ma-local.com", "password": "password123"}'

# Sign in to obtain the access_token:
curl -i -X POST http://localhost:54321/auth/v1/token?grant_type=password \
  -H "apikey: <LOCAL_ANON_KEY>" \
  -H "Content-Type: application/json" \
  -d '{"email": "customer@ma-local.com", "password": "password123"}'
```

#### Step 5: Execute Authenticated Spring Boot Call with Bearer Token
```bash
curl -i -X GET http://localhost:8080/api/v1/cart \
  -H "Authorization: Bearer <LOCAL_JWT_ACCESS_TOKEN>"
```
Spring Boot contacts `http://localhost:54321/auth/v1/.well-known/jwks.json`, verifies the RS256 signature, extracts the user UUID, maps authorities to `ROLE_CUSTOMER`, and executes the request.

---

### 5.4 End-to-End Verification & Smoke Test Runbook

Before submitting a Pull Request for any integration milestone, execute the following verification runbook:

#### 1. Code Compilation & Build Verification
```powershell
cd backend
.\mvnw.cmd clean test-compile
```
*Expected Result*: `BUILD SUCCESS`. Confirms zero compilation errors across all dependencies.

#### 2. Flyway Migration Verification
Ensure Flyway migrations apply cleanly to a clean database:
```bash
# Verify migrations
docker compose exec postgres psql -U ma_admin -d ma_ecommerce_db -c "SELECT version, description, success FROM flyway_schema_history;"
```
*Expected Result*: `V1`, `V1_1`, and `V1_2` show `success = true`.

#### 3. OpenAPI & Documentation Verification
Open your browser or run cURL:
```bash
curl -s http://localhost:8080/v3/api-docs | grep "openapi"
```
*Expected Result*: Returns valid JSON specification conforming to OpenAPI 3.0.

#### 4. Git Compliance Verification
```bash
# Verify current branch is a feature branch based on development:
git status
# Verify that no tracked branches point to main:
git branch -vv
```
*Expected Result*: Working branch is `feat/...` tracking `origin/development`. Zero interactions with `main`.

---

## 6. Conclusion & Executive Summary

The **MA Luxury E-Commerce Platform** establishes an industry-leading, high-performance architecture by fusing the strengths of **Supabase** (Serverless Identity, Low-Latency Realtime WebSockets, Global CDN Storage) with **Spring Boot 4.1.2** (Enterprise ACID Transactions, Pessimistic Stock Concurrency, Bakong KHQR Workflows, PostGIS Auditing).

By strictly adhering to the architectural boundaries defined in this document and enforcing the Git collaboration guardrails of `contribution.md` (active development on `development`, absolute prohibition on `main`), the engineering team will deliver a scalable, defect-free, and conflict-free platform.
