> [!NOTE] Historical document
> Superseded as an implementation reference. For active setup, API contracts, identity rules, and schema verification, see [ReadMe.md](../ReadMe.md), [API_CONTRACT_AND_DATABASE_SCHEMA.md](API_CONTRACT_AND_DATABASE_SCHEMA.md), [IDENTITY_AND_USER_PROVISIONING.md](IDENTITY_AND_USER_PROVISIONING.md), and [DATABASE_MIGRATION_AND_CONSTRAINT_VERIFICATION.md](DATABASE_MIGRATION_AND_CONSTRAINT_VERIFICATION.md).

# Unified Backend: Scaffolding, Architecture & API Convergence Guide

**Target Repository**: `ecommerce-MA-backend`  
**Target Tech Stack**: Spring Boot 3.3.x (Java 21), PostgreSQL 16 + PostGIS, Supabase Auth (OAuth2 Resource Server), Supabase Realtime (WebSockets), Redis, Bakong KHQR Engine.  
**Purpose**: Provide an immediate implementation roadmap to scaffold and construct the unified backend that natively serves both the **Flutter Mobile App** (`ecormmerce_ma`) and the **Angular Admin Portal** (`ecommerce-MA-admin-portal`).

---

## 1. Executive Summary & Current State

The `ecommerce-MA-backend` repository currently contains **comprehensive architectural specifications and canonical DDL**, but **zero runnable code**:
- No build configuration (`pom.xml` or `build.gradle`).
- No source tree (`src/main/java`).
- No database migration scripts (`db/migration`).
- No local development environment (`docker-compose.yml`).

To support both clients simultaneously, the backend must act as the **Single Source of Truth** for business transactions, stock locks, and order state machines, while letting Supabase handle user credentials and live WebSocket streaming:

```mermaid
flowchart TD
    subgraph Clients
        Mobile["Flutter Mobile App (Customer)"]
        Admin["Angular Admin Portal (Merchant)"]
    end

    subgraph SupabaseCloud ["Supabase Engine"]
        SupaAuth["Supabase Auth (Issues RS256 JWT)"]
        SupaRT["Supabase Realtime (Live Coordinates & Payment Events)"]
        SupaStorage["Supabase Storage (Product Media)"]
    end

    subgraph SpringBoot ["Unified Spring Boot 3.x Backend"]
        Security["OAuth2 Resource Server (Validates Supabase JWKS)"]
        
        subgraph CustomerControllers ["Customer API (/api/v1/*)"]
            TaxonomyCtrl["Taxonomy & Departments"]
            CatalogCtrl["Product Catalog & Trigram Search"]
            CartCtrl["Variant-based Shopping Bag"]
            CheckoutCtrl["Pessimistic Order & Bakong KHQR"]
        end

        subgraph AdminControllers ["Admin API (/api/v1/admin/*)"]
            AdminOrderCtrl["Order Pipeline & Courier Dispatch"]
            AdminCatalogCtrl["Catalog CRUD & Variant Stock Matrix"]
            AdminAnalyticsCtrl["KPI Cards & Revenue ECharts"]
            AdminCourierCtrl["Courier Fleet & Shift Manager"]
        end

        subgraph CoreEngine ["Transactional Core Services"]
            OrderStateMachine["Order State Machine (9 States)"]
            InventoryLockSvc["Pessimistic Stock Reservation"]
            PostGisGeoSvc["PostGIS Spatial Routing & Radius"]
            KhqrSvc["Bakong KHQR Generator & Verification"]
        end
    end

    subgraph Persistence ["Persistence Layer"]
        Postgres[("PostgreSQL 16 + PostGIS")]
        RedisCache[("Redis (Product Cache)")]
    end

    Mobile -->|1. Sign in| SupaAuth
    Admin -->|1. Admin Sign in| SupaAuth
    Mobile -->|Bearer JWT| CustomerControllers
    Admin -->|Bearer JWT (ROLE_ADMIN)| AdminControllers
    Security --- CustomerControllers & AdminControllers

    CustomerControllers & AdminControllers --> CoreEngine
    CoreEngine --> Postgres & RedisCache
    CoreEngine -.->|Broadcast Event| SupaRT
```

---

## 2. Infrastructure Setup: Docker Compose

Create [`docker-compose.yml`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/docker-compose.yml) in the root of `ecommerce-MA-backend` to spin up local development infrastructure with PostGIS and Redis in one command:

```yaml
version: '3.8'

services:
  postgres:
    image: postgis/postgis:16-3.4
    container_name: ma-ecommerce-postgres
    restart: always
    environment:
      POSTGRES_DB: ma_ecommerce_db
      POSTGRES_USER: ma_admin
      POSTGRES_PASSWORD: ma_secret_password_2026
    ports:
      - "5432:5432"
    volumes:
      - postgres_data:/var/lib/postgresql/data
      - ./docs/DATABASE_CANONICAL_SCHEMA.md:/docker-entrypoint-initdb.d/init.sql:ro
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U ma_admin -d ma_ecommerce_db"]
      interval: 10s
      timeout: 5s
      retries: 5

  redis:
    image: redis:7.2-alpine
    container_name: ma-ecommerce-redis
    restart: always
    ports:
      - "6379:6379"
    volumes:
      - redis_data:/data

volumes:
  postgres_data:
  redis_data:
```

---

## 3. Project Scaffolding & Dependencies (`pom.xml`)

Initialize Spring Boot 3.3.x with Java 21:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.3.4</version>
        <relativePath/>
    </parent>
    <groupId>com.ma.ecommerce</groupId>
    <artifactId>ecommerce-backend</artifactId>
    <version>1.0.0-SNAPSHOT</version>
    <name>ecommerce-backend</name>
    <description>Unified Spring Boot Backend for MA E-Commerce</description>

    <properties>
        <java.version>21</java.version>
        <hibernate.version>6.5.3.Final</hibernate.version>
    </properties>

    <dependencies>
        <!-- Spring Boot Web & Security -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-security</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-oauth2-resource-server</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>

        <!-- Persistence & Database -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-jpa</artifactId>
        </dependency>
        <dependency>
            <groupId>org.postgresql</groupId>
            <artifactId>postgresql</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>org.hibernate.orm</groupId>
            <artifactId>hibernate-spatial</artifactId>
            <version>${hibernate.version}</version>
        </dependency>
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-core</artifactId>
        </dependency>
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-database-postgresql</artifactId>
        </dependency>

        <!-- Caching -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-redis</artifactId>
        </dependency>

        <!-- Utilities -->
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>
        <dependency>
            <groupId>com.google.zxing</groupId>
            <artifactId>core</artifactId>
            <version>3.5.3</version>
        </dependency>

        <!-- Testing -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.springframework.security</groupId>
            <artifactId>spring-security-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>
</project>
```

---

## 4. Package Structure Blueprint

```
com.ma.ecommerce
├── config
│   ├── SecurityConfig.java               // Resource server, CORS for Angular & Mobile
│   ├── SupabaseJwtAuthConverter.java     // Maps Supabase JWT claims to Spring GrantedAuthorities
│   ├── PostGisConfig.java                // JTS Geometry Type serializers
│   └── RedisConfig.java                  // CacheManager for hot catalog products
├── security
│   ├── UserContext.java                  // ThreadLocal accessor for current authenticated user
│   └── UserRole.java                     // ROLE_CUSTOMER, ROLE_COURIER, ROLE_ADMIN
├── domain
│   ├── entity
│   │   ├── DepartmentEntity.java
│   │   ├── CategoryEntity.java
│   │   ├── SubcategoryEntity.java
│   │   ├── ProductEntity.java            // Dual ID: int id + UUID uuidId
│   │   ├── ProductVariantEntity.java     // SKU, Stock quantity, Color, Size
│   │   ├── OrderEntity.java              // Status, Shipping address snapshot, Totals
│   │   ├── OrderItemEntity.java
│   │   ├── OrderStatusHistoryEntity.java // Immutable audit log
│   │   ├── CourierEntity.java
│   │   ├── DeliveryTrackingLogEntity.java // PostGIS geometry(Point, 4326)
│   │   └── CouponEntity.java
│   ├── enums
│   │   ├── OrderStatus.java              // 9-state canonical enum
│   │   ├── PaymentMethod.java            // BAKONG_KHQR, CASH_ON_DELIVERY
│   │   └── VehicleType.java
│   └── repository
│       ├── ProductRepository.java        // Trigram fuzzy search + spatial filters
│       ├── ProductVariantRepository.java // Pessimistic lock stock query
│       ├── OrderRepository.java
│       └── CourierRepository.java        // PostGIS ST_DWithin courier discovery
├── service
│   ├── OrderService.java                 // Atomic order placement & state transition
│   ├── InventoryService.java             // Pessimistic stock reservation
│   ├── BakongKhqrService.java            // Dynamic KHQR string & MD5 checksum
│   ├── TrackingService.java              // Realtime WebSocket broadcast & PostGIS audit
│   └── AnalyticsService.java             // Admin revenue aggregates & KPI cards
└── controller
    ├── customer                          // Prefixed /api/v1/*
    │   ├── TaxonomyController.java
    │   ├── CatalogController.java
    │   ├── CartController.java
    │   ├── CheckoutController.java
    │   └── CustomerOrderController.java
    └── admin                             // Prefixed /api/v1/admin/* (PreAuthorize ROLE_ADMIN)
        ├── AdminOrderController.java
        ├── AdminCatalogController.java
        ├── AdminVariantStockController.java // Matches Angular /admin/variants/{id}/stock
        ├── AdminCourierController.java
        └── AdminAnalyticsController.java    // Matches Angular /admin/analytics/*
```

---

## 5. Key Architecture Solutions

### 5.1 Dual-ID Strategy: Bridging Mobile and Admin
- **The Challenge**: The legacy Flutter mobile mock UI expects integer IDs (`Product.id: 101`), whereas the modern Angular Admin Portal and canonical PostgreSQL schema utilize UUIDs (`uuid_id: "f47ac10b-..."`).
- **The Solution**: 
  In `ProductEntity.java`:
  ```java
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id; // Returned to Flutter for seamless UI backwards compatibility

  @Column(name = "uuid_id", nullable = false, unique = true, updatable = false)
  private UUID uuidId = UUID.randomUUID(); // Returned to Angular Admin & used as global REST ID
  ```
  Both controllers allow querying by either the integer `id` or the `uuidId`.

### 5.2 Concurrency Safeguard: Pessimistic Stock Reservation
When a customer places an order (`POST /api/v1/checkout/place-order`), stock must be deducted atomically to prevent double-selling limited-edition items:

```java
@Repository
public interface ProductVariantRepository extends JpaRepository<ProductVariantEntity, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM ProductVariantEntity v WHERE v.id = :id")
    Optional<ProductVariantEntity> findByIdWithPessimisticLock(@Param("id") UUID id);
}
```

### 5.3 Order State Machine (9 States)
Enforce strict transitions inside `OrderService.java`:
```java
public void transition(UUID orderId, OrderStatus targetStatus, UUID triggeredBy, String note) {
    OrderEntity order = orderRepository.findById(orderId)
        .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));
        
    OrderStatus current = order.getStatus();
    if (!current.canTransitionTo(targetStatus)) {
        throw new IllegalStateException("Cannot transition order from " + current + " to " + targetStatus);
    }

    order.setStatus(targetStatus);
    orderRepository.save(order);

    // Save audit history log
    OrderStatusHistoryEntity history = OrderStatusHistoryEntity.builder()
        .order(order)
        .fromStatus(current.name())
        .toStatus(targetStatus.name())
        .changedBy(triggeredBy)
        .note(note)
        .changedAt(Instant.now())
        .build();
    orderStatusHistoryRepository.save(history);

    // Broadcast update to Supabase Realtime channel
    supabaseBroadcastService.emitOrderEvent(order.getId(), targetStatus);
}
```

---

## 6. Implementation Checklist & Phased Milestones

- [ ] **Milestone 1**: Boot `docker-compose.yml` with Postgres 16 (PostGIS) and initialize schema.
- [ ] **Milestone 2**: Scaffold Spring Boot `pom.xml`, configure Supabase JWT validator in `SecurityConfig`.
- [ ] **Milestone 3**: Implement Taxonomy & Catalog endpoints (`/departments`, `/catalog/products`). Verify Flutter mobile loads categories and products from live backend.
- [ ] **Milestone 4**: Implement Variant-based Cart & Checkout preview (`/cart`, `/checkout/preview`).
- [ ] **Milestone 5**: Implement Bakong KHQR engine & Order placement with pessimistic stock locking (`/checkout/place-order`).
- [ ] **Milestone 6**: Implement Admin API endpoints (`/admin/orders`, `/admin/variants/{id}/stock`, `/admin/analytics/*`). Switch Admin Portal `environment.useMockData` to `false` and verify live tables and charts.
- [ ] **Milestone 7**: Integrate PostGIS radius search for closest couriers (`/admin/orders/{id}/courier-suggestions`) and live courier telemetry streaming.
