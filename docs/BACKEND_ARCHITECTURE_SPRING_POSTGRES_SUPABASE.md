# MA E-Commerce: Backend Architecture Specification
**Technologies**: Spring Boot 3.x (Java 21 / Kotlin), PostgreSQL with PostGIS, Supabase Auth & Realtime

> [!NOTE]
> **Database Schema**: This document references the canonical schema defined in [`DATABASE_CANONICAL_SCHEMA.md`](DATABASE_CANONICAL_SCHEMA.md). All table definitions, columns, and constraints are authoritative only in that file.

---

## 1. Architectural Philosophy: The Dual-Power Model

The system employs a decoupled, high-performance hybrid architecture that capitalizes on the strengths of both **Enterprise Java** and **Serverless Identity & WebSockets**:

```mermaid
flowchart TD
    subgraph Clients ["Client Applications"]
        Flutter["Flutter Mobile App (Customer & Courier)"]
        AdminReact["React.js (TSX) Admin Portal"]
    end

    subgraph SupabaseLayer ["Supabase Cloud / Engine"]
        SupaAuth["Supabase Auth (OIDC, Social, JWT)"]
        SupaRT["Supabase Realtime (WebSocket Broadcast)"]
        SupaStorage["Supabase Storage (CDN S3)"]
    end

    subgraph SpringBoot ["Core Backend Engine (Spring Boot 3.x)"]
        Security["Spring Security (Supabase JWT Validator / JWKS)"]
        OrderController["Order & Checkout Controller"]
        CatalogController["Catalog & Inventory Controller"]
        TrackingController["Dispatch & Geo Controller"]
        PaymentController["Payment Webhook Controller"]
        
        OrderService["Order State Machine (Saga)"]
        InventoryService["Inventory Lock Service (Pessimistic)"]
        GeoService["PostGIS Routing & Geospatial Service"]
    end

    subgraph Persistence ["Persistence Layer"]
        Postgres[("PostgreSQL 16 + PostGIS")]
        RedisCache[("Redis (Hot Product Cache & Rate Limit)")]
    end

    subgraph ThirdParty ["External Cloud Gateways"]
        Stripe["Stripe / Payment Gateway"]
        Directions["Mapbox / Google Directions API"]
        FCM["Firebase Cloud Messaging"]
    end

    %% Auth Flows
    Flutter -->|1. Sign in / Sign up| SupaAuth
    AdminReact -->|1. Admin Sign in| SupaAuth
    SupaAuth -->|2. Signed RS256 JWT (Claims: user_id, role)| Flutter & AdminReact

    %% Client to Spring Boot
    Flutter -->|3. Bearer JWT API Calls| Security
    AdminReact -->|3. Bearer JWT API Calls (ROLE_ADMIN)| Security
    Security --> OrderController & CatalogController & TrackingController & PaymentController

    %% Internal Spring Boot Services
    OrderController --> OrderService
    CatalogController --> InventoryService
    TrackingController --> GeoService

    %% Persistence
    OrderService & InventoryService & GeoService -->|JPA / Hibernate Spatial| Postgres
    CatalogController -->|Cache-aside| RedisCache

    %% Realtime & Map Tracking
    Flutter -->|Live Courier GPS Broadcast| SupaRT
    SupaRT -->|Sub-50ms Coordinate Stream| Flutter & AdminReact
    TrackingController -->|Audit Log / Route Checkpoint| Postgres
    TrackingController -->|Calculate ETA & Route| Directions

    %% Payment & Push
    PaymentController --> Stripe
    OrderService --> FCM
    CatalogController --> SupaStorage
```

### Separation of Responsibilities

1. **Supabase Auth**:
   - Manages user credentials, social logins (Google, Apple), passwordless OTP, and MFA.
   - Issues industry-standard JWTs containing user claims (`sub`, `email`, `user_metadata`, custom claims like `role: ROLE_ADMIN | ROLE_CUSTOMER | ROLE_COURIER`).
   - Completely eliminates the burden of custom password hashing, token refreshment, and security compliance from the Java backend.

2. **Spring Boot 3.x**:
   - Acts as an OAuth2 Resource Server. Validates the incoming Supabase JWT token on every request against Supabase’s public key (JWKS) or shared HMAC secret.
   - Handles all **stateful business logic**: ACID transactions, stock deduction with concurrency safeguards, order state transitions, coupon calculation, and payment webhook reconciliation.
   - Enforces strict Role-Based Access Control (`@PreAuthorize("hasRole('ADMIN')")`).

3. **PostgreSQL with PostGIS**:
   - Shared relational database holding users, products, variants, orders, addresses, and spatial geometries (`geometry(Point, 4326)`).
   - PostGIS extension allows calculation of distance between stores, couriers, and customers directly at the database engine layer via `ST_Distance` and `ST_DWithin`.

4. **Supabase Realtime**:
   - WebSocket broadcast channel (`orders:{orderId}:tracking`) enabling direct client-to-client and server-to-client streaming.
   - Courier phones broadcast raw GPS coordinates directly to the Supabase channel, allowing the Customer Flutter app and React Admin portal to receive live vehicle motion without bottlenecking Spring Boot worker threads.

---

## 2. Spring Boot Core Architecture & Module Design

### 2.1 Package & Layer Structure

```
com.ma.ecommerce
├── config
│   ├── SecurityConfig.java          // JWT Decoder, CORS, CSRF, Route Rules
│   ├── PostGisConfig.java           // Hibernate Spatial & JTS Type Registration
│   ├── RedisConfig.java             // RedisTemplate & CacheManager
│   └── WebMvcConfig.java            // Interceptors, Rate Limiting
├── security
│   ├── SupabaseJwtAuthConverter.java // Converts Supabase JWT to Spring GrantedAuthorities
│   ├── UserContext.java             // ThreadLocal / SecurityContext holder for CurrentUser
│   └── Role.java                    // Enum: ROLE_CUSTOMER, ROLE_COURIER, ROLE_ADMIN
├── domain
│   ├── entity                       // JPA Entities (Product, Order, User, Variant)
│   ├── enums                        // OrderStatus, PaymentStatus, Department
│   └── repository                   // Spring Data JPA + PostGIS Spatial Repositories
├── service
│   ├── impl
│   ├── AuthService.java             // JIT User Profile Sync
│   ├── ProductCatalogService.java   // Search, Filter, Multi-variant Management
│   ├── OrderProcessingService.java  // Checkout, Stock Reservation, State Machine
│   ├── DeliveryDispatchService.java // PostGIS Courier Assignment & Tracking Logs
│   └── PaymentService.java          // Webhook validation & refund execution
├── controller
│   ├── customer                     // /api/v1/customer/* (App endpoints)
│   ├── courier                      // /api/v1/courier/* (Driver dispatch & checkpoints)
│   ├── admin                        // /api/v1/admin/* (React Admin Portal endpoints)
│   └── webhook                      // /api/v1/webhooks/* (Stripe / Payment providers)
└── dto
    ├── request
    └── response
```

---

## 3. Supabase JWT Authentication in Spring Boot

### 3.1 Spring Security Configuration (`SecurityConfig.java`)

```java
package com.ma.ecommerce.config;

import com.ma.ecommerce.security.SupabaseJwtAuthConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {

    @Value("${supabase.jwt.secret}")
    private String jwtSecret;

    private final SupabaseJwtAuthConverter jwtAuthConverter;

    public SecurityConfig(SupabaseJwtAuthConverter jwtAuthConverter) {
        this.jwtAuthConverter = jwtAuthConverter;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(Customizer.withDefaults())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // Public Endpoints
                .requestMatchers(HttpMethod.GET, "/api/v1/catalog/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/banners/**").permitAll()
                .requestMatchers("/api/v1/webhooks/**").permitAll()
                .requestMatchers("/swagger-ui/**", "/v3/api-docs/**").permitAll()

                // Courier Role Endpoints
                .requestMatchers("/api/v1/courier/**").hasRole("COURIER")

                // Admin Portal Endpoints
                .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")

                // Customer Authenticated Endpoints
                .requestMatchers("/api/v1/cart/**", "/api/v1/orders/**", "/api/v1/user/**").authenticated()

                .anyRequest().authenticated()
            )
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt
                    .decoder(jwtDecoder())
                    .jwtAuthenticationConverter(jwtAuthConverter)
                )
            );

        return http.build();
    }

    @Bean
    public JwtDecoder jwtDecoder() {
        byte[] secretBytes = jwtSecret.getBytes(StandardCharsets.UTF_8);
        SecretKeySpec keySpec = new SecretKeySpec(secretBytes, "HmacSHA256");
        return NimbusJwtDecoder.withSecretKey(keySpec).build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(List.of(
            "http://localhost:5173", 
            "http://localhost:3000", 
            "https://admin.yourdomain.com", 
            "https://*.yourdomain.com"
        ));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Requested-With"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
```

### 3.2 Extracting Roles & Claims (`SupabaseJwtAuthConverter.java`)

```java
package com.ma.ecommerce.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

@Component
public class SupabaseJwtAuthConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Collection<GrantedAuthority> authorities = new ArrayList<>();

        // 1. Check user_metadata -> role (Custom claim set by Supabase Auth)
        Map<String, Object> userMetadata = jwt.getClaim("user_metadata");
        if (userMetadata != null && userMetadata.containsKey("role")) {
            String role = (String) userMetadata.get("role");
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role.toUpperCase()));
        }

        // 2. Fallback to app_metadata -> role (Supabase service role or RLS role)
        Map<String, Object> appMetadata = jwt.getClaim("app_metadata");
        if (appMetadata != null && appMetadata.containsKey("role")) {
            String role = (String) appMetadata.get("role");
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role.toUpperCase()));
        }

        // Default to CUSTOMER if no role specified
        if (authorities.isEmpty()) {
            authorities.add(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
        }

        return new JwtAuthenticationToken(jwt, authorities, jwt.getSubject());
    }
}
```

---

## 4. Concurrency & High-Volume Inventory Safeguards

In high-fashion flash sales (e.g., limited luxury drops), multiple customers attempt to purchase the exact same size/color variant simultaneously.

### Pessimistic Locking in Spring Data JPA

```java
package com.ma.ecommerce.domain.repository;

import com.ma.ecommerce.domain.entity.ProductVariant;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, UUID> {

    /**
     * SELECT ... FOR UPDATE ensures row-level lock on the variant row, 
     * preventing race conditions during checkout deduction.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM ProductVariant v WHERE v.id = :id")
    Optional<ProductVariant> findByIdForUpdate(@Param("id") UUID id);
}
```

### Transactional Checkout Deduction Logic

```java
@Service
@Transactional
public class OrderProcessingServiceImpl implements OrderProcessingService {

    private final ProductVariantRepository variantRepo;
    private final OrderRepository orderRepo;

    @Override
    public OrderResponse createOrder(UUID customerId, CheckoutRequest request) {
        List<OrderItem> items = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;

        for (CartItemRequest item : request.getItems()) {
            // 1. Acquire row lock
            ProductVariant variant = variantRepo.findByIdForUpdate(item.getVariantId())
                .orElseThrow(() -> new ResourceNotFoundException("Variant not found"));

            // 2. Validate stock
            if (variant.getStockQuantity() < item.getQuantity()) {
                throw new InsufficientStockException("Item " + variant.getSku() + " is out of stock!");
            }

            // 3. Atomically decrement stock
            variant.setStockQuantity(variant.getStockQuantity() - item.getQuantity());
            variantRepo.save(variant);

            // 4. Calculate pricing
            BigDecimal price = variant.getPriceOverride() != null ? variant.getPriceOverride() : variant.getProduct().getBasePrice();
            subtotal = subtotal.add(price.multiply(BigDecimal.valueOf(item.getQuantity())));

            items.add(OrderItem.builder()
                .variant(variant)
                .quantity(item.getQuantity())
                .unitPrice(price)
                .build());
        }

        // 5. Persist order with status PAYMENT_PENDING
        Order order = Order.builder()
            .orderNumber(OrderNumberGenerator.generate())
            .customerId(customerId)
            .status(OrderStatus.PAYMENT_PENDING)
            .subtotal(subtotal)
            .items(items)
            .build();

        return orderRepo.save(order).toDto();
    }
}
```

---

## 5. PostGIS Spatial Distance & Courier Routing Engine

PostgreSQL PostGIS provides exact spatial calculation for matching delivery drivers to nearest orders and computing straight-line geodistance.

### Spatial Distance Calculation Query in Spring Data JPA

```java
public interface OrderRepository extends JpaRepository<Order, UUID> {

    /**
     * Finds active pending dispatch orders within a given radius (meters) 
     * from the courier's current GPS coordinate.
     * Note: Relies on canonical order_status_enum ('READY_FOR_PICKUP') and orders.pickup_location.
     */
    @Query(value = """
        SELECT o.* FROM orders o
        WHERE o.status = 'READY_FOR_PICKUP'
        AND ST_DWithin(
            o.pickup_location,
            ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography,
            :radiusMeters
        )
        ORDER BY ST_Distance(
            o.pickup_location,
            ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography
        ) ASC
        LIMIT 20
        """, nativeQuery = true)
    List<Order> findNearestOrdersForCourier(
        @Param("longitude") double longitude,
        @Param("latitude") double latitude,
        @Param("radiusMeters") double radiusMeters
    );
}
```

---

## 6. Docker & Local Production Orchestration

### `docker-compose.yml`

```yaml
version: '3.8'

services:
  # 1. PostgreSQL 16 with PostGIS
  postgres:
    image: postgis/postgis:16-3.4
    container_name: ma_postgres
    restart: always
    environment:
      POSTGRES_DB: ma_ecommerce_db
      POSTGRES_USER: postgres
      POSTGRES_PASSWORD: postgrespassword
    ports:
      - "5432:5432"
    volumes:
      - pgdata:/var/lib/postgresql/data

  # 2. Redis Cache
  redis:
    image: redis:7-alpine
    container_name: ma_redis
    ports:
      - "6379:6379"

  # 3. Spring Boot Backend
  backend:
    build:
      context: ./backend
      dockerfile: Dockerfile
    container_name: ma_backend
    restart: always
    depends_on:
      - postgres
      - redis
    ports:
      - "8080:8080"
    environment:
      SPRING_DATASOURCE_URL: jdbc:postgresql://postgres:5432/ma_ecommerce_db
      SPRING_DATASOURCE_USERNAME: postgres
      SPRING_DATASOURCE_PASSWORD: postgrespassword
      SPRING_DATA_REDIS_HOST: redis
      SUPABASE_URL: ${SUPABASE_URL}
      SUPABASE_JWT_SECRET: ${SUPABASE_JWT_SECRET}

volumes:
  pgdata:
```
