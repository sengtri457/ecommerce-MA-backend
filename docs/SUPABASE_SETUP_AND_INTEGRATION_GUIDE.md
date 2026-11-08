# Supabase Setup & Spring Boot Integration Guide

**Project**: MA E-Commerce Platform  
**Target Backend**: Spring Boot 3.3+ / 3.4+ (Java 21 LTS) + Supabase (Auth, PostgreSQL, Realtime, Storage)  
**Audience**: Backend Developers, DevOps, Mobile (Flutter) & Admin Portal Engineers  

---

## 1. Executive Summary: The Dual-Power Model

The MA E-Commerce platform utilizes the **Dual-Power Architecture**:
* **Supabase** acts as the **Identity Provider (IDP)**, **Realtime Streaming Pipeline**, and **Object Storage Engine**.
* **Spring Boot** acts as the **Core Transactional Engine**, handling strict business rules, inventory locks (pessimistic reservation), payment workflows (Bakong KHQR), and order state transitions.

```mermaid
flowchart TD
    subgraph Clients ["Client Applications"]
        Flutter["Flutter Mobile App (Customer & Courier)"]
        AdminReact["Angular / Web Admin Portal"]
    end

    subgraph SupabaseCloud ["Supabase Engine"]
        SupaAuth["Supabase Auth (OIDC, Social, JWT)"]
        SupaRT["Supabase Realtime (WebSocket Broadcast)"]
        SupaStorage["Supabase Storage (CDN S3)"]
        SupaDB[("Supabase PostgreSQL 16 + PostGIS")]
    end

    subgraph SpringBoot ["Core Backend Engine (Spring Boot)"]
        Security["Spring Security (OAuth2 Resource Server / JWKS)"]
        OrderModule["Order & Checkout State Machine"]
        InventoryModule["Pessimistic Inventory Lock"]
        PaymentModule["Bakong KHQR & Webhooks"]
    end

    %% Auth Flow
    Flutter -->|1. Sign in / Sign up| SupaAuth
    AdminReact -->|1. Admin Sign in| SupaAuth
    SupaAuth -->|2. Returns Signed RS256 JWT| Flutter & AdminReact

    %% API Calls to Spring Boot
    Flutter -->|3. Bearer JWT API Calls| Security
    AdminReact -->|3. Bearer JWT API Calls| Security
    Security --> OrderModule & InventoryModule & PaymentModule

    %% Persistence
    OrderModule & InventoryModule -->|4. ACID Transactions (HikariCP / SSL)| SupaDB

    %% Realtime & Storage
    Flutter -->|5. Courier GPS Stream| SupaRT
    AdminReact -->|Live Map Tracking| SupaRT
    AdminReact -->|Upload Product Photos| SupaStorage
```

---

## 2. Supabase Project Setup & Credentials

### Step 1: Create a Supabase Project
1. Log in to [Supabase Console](https://supabase.com/dashboard).
2. Click **New Project** and select your organization.
3. Configure the project:
   - **Name**: `ma-ecommerce`
   - **Database Password**: Generate and securely store a strong password (minimum 16 characters).
   - **Region**: Choose the region closest to Cambodia/Southeast Asia (e.g., `Singapore - ap-southeast-1`).
   - Click **Create new project**.

### Step 2: Retrieve API Keys and Endpoints
Navigate to **Project Settings** → **API**:
* **Project URL**: `https://<your-project-ref>.supabase.co`
* **Anon (public) Key**: Used by Flutter and Admin frontend for Auth, Realtime, and public Storage.
* **Service Role (secret) Key**: **NEVER** expose this in client apps. Kept only for backend administration tasks if necessary.

### Step 3: Retrieve JWT & JWKS Verification Keys
Navigate to **Project Settings** → **Authentication** → **JWT Settings**:
* **JWT Secret**: Used for legacy HMAC HS256 verification (if enabled).
* **JWKS Endpoint (Recommended)**:  
  `https://<your-project-ref>.supabase.co/auth/v1/.well-known/jwks.json`  
  Spring Boot uses this URI to automatically fetch and cache Supabase's public keys to verify asymmetric (RS256 / ES256) JWT signatures.

---

## 3. Database Connection: Spring Boot to Supabase

Supabase provides two database connection mechanisms in **Project Settings** → **Database**:

### 1. Direct Connection vs. Supavisor Connection Pooler

| Mode | Port | URL Format | Best Used For |
|---|---|---|---|
| **Direct Connection** | `5432` | `db.<ref>.supabase.co:5432` | **Flyway Migrations** and long-lived server instances with IPv6 or VPC direct access. |
| **Transaction Pooler (Supavisor)** | `6543` | `aws-0-<region>.pooler.supabase.com:6543` | High-traffic serverless/microservices. *(Note: Not suitable for prepared statements without tuning).* |
| **Session Pooler (Supavisor)** | `5432` | `aws-0-<region>.pooler.supabase.com:5432` | **Recommended for Spring Boot JPA/Hibernate** with HikariCP connection pooling. |

### 2. Spring Boot `application-supabase.properties` Configuration

Create a Spring profile `application-supabase.properties` (or activate via environment variables):

```properties
# ==========================================
# SUPABASE POSTGRESQL DATASOURCE
# ==========================================
# Using Session Pooler (port 5432) or Direct Connection:
spring.datasource.url=jdbc:postgresql://${SUPABASE_DB_HOST:aws-0-ap-southeast-1.pooler.supabase.com}:${SUPABASE_DB_PORT:5432}/${SUPABASE_DB_NAME:postgres}?sslmode=require

spring.datasource.username=${SUPABASE_DB_USER:postgres.your-project-ref}
spring.datasource.password=${SUPABASE_DB_PASSWORD}
spring.datasource.driver-class-name=org.postgresql.Driver

# ==========================================
# HIKARICP CONNECTION POOL TUNING
# ==========================================
# Keep maximum pool size reasonable to prevent exhausting Supabase connection quotas:
spring.datasource.hikari.maximum-pool-size=10
spring.datasource.hikari.minimum-idle=2
spring.datasource.hikari.idle-timeout=30000
spring.datasource.hikari.max-lifetime=1800000
spring.datasource.hikari.connection-timeout=20000

# ==========================================
# JPA & HIBERNATE
# ==========================================
spring.jpa.hibernate.ddl-auto=validate
spring.jpa.open-in-view=false
spring.jpa.show-sql=false
spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect

# ==========================================
# FLYWAY MIGRATION OVER SUPABASE
# ==========================================
spring.flyway.enabled=true
spring.flyway.baseline-on-migrate=true
spring.flyway.schemas=public
spring.flyway.locations=classpath:db/migration

# ==========================================
# SECURITY MODE: SUPABASE JWT
# ==========================================
app.security.mode=supabase-jwt
spring.security.oauth2.resourceserver.jwt.jwk-set-uri=https://${SUPABASE_PROJECT_REF}.supabase.co/auth/v1/.well-known/jwks.json
```

> [!IMPORTANT]
> Always append `?sslmode=require` to your JDBC URL when connecting to Supabase PostgreSQL over the internet.

---

## 4. Spring Security: Supabase JWT Verification

When the Flutter app or Admin portal calls Spring Boot, it passes the Supabase access token in the header:
```http
Authorization: Bearer <SUPABASE_JWT_ACCESS_TOKEN>
```

### 1. Decoding Supabase JWT Claims
Supabase JWTs contain the following standard claims:
```json
{
  "iss": "https://<your-ref>.supabase.co/auth/v1",
  "sub": "b2f69cb6-92c2-402a-9cb5-961ec29d7f02",
  "aud": "authenticated",
  "exp": 1731112345,
  "email": "user@example.com",
  "phone": "+85512345678",
  "app_metadata": {
    "provider": "email",
    "roles": ["CUSTOMER"]
  },
  "user_metadata": {
    "first_name": "Seng",
    "last_name": "Tri",
    "role": "CUSTOMER"
  },
  "role": "authenticated"
}
```

### 2. Custom Role Converter (`SupabaseJwtAuthenticationConverter`)
Spring Security requires mapping the roles from `app_metadata.roles` or `user_metadata.role` to Spring `GrantedAuthority` (e.g. `ROLE_CUSTOMER`, `ROLE_ADMIN`, `ROLE_COURIER`):

```java
package com.ma.backend.security.jwt;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

@Component
public class SupabaseJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Set<GrantedAuthority> authorities = new HashSet<>();

        // 1. Extract roles from app_metadata.roles (Array or String)
        Map<String, Object> appMetadata = jwt.getClaim("app_metadata");
        if (appMetadata != null && appMetadata.containsKey("roles")) {
            Object rolesObj = appMetadata.get("roles");
            if (rolesObj instanceof List<?> list) {
                list.forEach(r -> authorities.add(new SimpleGrantedAuthority("ROLE_" + r.toString().toUpperCase())));
            } else if (rolesObj instanceof String str) {
                authorities.add(new SimpleGrantedAuthority("ROLE_" + str.toUpperCase()));
            }
        }

        // 2. Fallback to user_metadata.role
        Map<String, Object> userMetadata = jwt.getClaim("user_metadata");
        if (userMetadata != null && userMetadata.containsKey("role")) {
            String role = userMetadata.get("role").toString().toUpperCase();
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
        }

        // 3. Fallback to default authenticated role if no custom roles assigned
        if (authorities.isEmpty()) {
            authorities.add(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
        }

        // Use 'sub' (User UUID) as the principal name
        return new JwtAuthenticationToken(jwt, authorities, jwt.getSubject());
    }
}
```

### 3. Activating Dual-Mode Security in `SecurityConfig.java`

We support both `app.security.mode=dev-basic` (for local mock testing without internet) and `app.security.mode=supabase-jwt` (production/staging with real Supabase Auth):

```java
if ("supabase-jwt".equalsIgnoreCase(securityMode)) {
    http.oauth2ResourceServer(oauth2 -> oauth2
            .jwt(jwt -> jwt.jwtAuthenticationConverter(supabaseJwtAuthenticationConverter))
    );
} else {
    http.httpBasic(Customizer.withDefaults());
}
```

### 4. Accessing Authenticated User in Controllers
In any Spring Boot controller or service, you can access the authenticated Supabase user's UUID:

```java
@GetMapping("/me")
public ResponseEntity<SuccessResponse<UserProfileResponse>> getCurrentUser(
        @AuthenticationPrincipal Jwt jwt) {
    
    UUID supabaseUserId = UUID.fromString(jwt.getSubject()); // 'sub' claim
    String email = jwt.getClaimAsString("email");
    
    return ResponseEntity.ok(ApiResponseUtil.success(
        userService.getProfile(supabaseUserId)
    ));
}
```

---

## 5. Supabase Storage Setup (Media & Assets)

Product images, category banners, and courier delivery receipts are stored in **Supabase Storage**.

### Storage Buckets to Create
Navigate to **Storage** in the Supabase Dashboard and create:
1. `catalog-media` (Public Bucket):
   - For product cover photos, thumbnail variants, and category banners.
   - Public access: **Enabled** (served via Supabase Global CDN).
2. `delivery-proofs` (Private Bucket):
   - For courier delivery photos and customer signatures.
   - Public access: **Disabled** (accessed via signed URLs generated by Spring Boot or Flutter).

### Recommended Storage Policies (RLS)
Execute the following in Supabase **SQL Editor**:

```sql
-- Allow anyone to read catalog images
CREATE POLICY "Public Catalog Media Read" 
ON storage.objects FOR SELECT 
USING (bucket_id = 'catalog-media');

-- Allow authenticated Admins to upload catalog media
CREATE POLICY "Admin Catalog Media Upload" 
ON storage.objects FOR INSERT 
TO authenticated 
WITH CHECK (
    bucket_id = 'catalog-media' AND 
    (auth.jwt() -> 'app_metadata' ->> 'role') = 'ADMIN'
);

-- Allow authenticated Couriers to upload delivery proofs
CREATE POLICY "Courier Delivery Proof Upload" 
ON storage.objects FOR INSERT 
TO authenticated 
WITH CHECK (
    bucket_id = 'delivery-proofs' AND 
    (auth.jwt() -> 'app_metadata' ->> 'role') = 'COURIER'
);
```

---

## 6. Supabase Realtime Setup (Live Courier GPS)

### The Architectural Advantage
Courier coordinates update every 1-3 seconds. If all couriers hit Spring Boot REST endpoints every second, database write throughput degrades rapidly. Instead:

1. The **Courier Mobile App** connects to Supabase Realtime WebSocket channel:
   ```typescript
   const channel = supabase.channel(`tracking:${deliveryId}`);
   channel.send({
     type: 'broadcast',
     event: 'location_update',
     payload: { lat: 11.5564, lng: 104.9282, heading: 45, speed: 28.5 }
   });
   ```
2. The **Customer Mobile App** listens directly to the channel:
   ```typescript
   supabase.channel(`tracking:${deliveryId}`)
     .on('broadcast', { event: 'location_update' }, ({ payload }) => {
       updateCourierMarkerOnMap(payload.lat, payload.lng);
     })
     .subscribe();
   ```
3. **Spring Boot's Role**:
   - Spring Boot receives checkpoints (e.g. every 60 seconds or on status changes like `PICKED_UP` and `DELIVERED`) to persist permanent audit history into PostgreSQL using PostGIS `geometry(Point, 4326)`.

---

## 7. Environment Variables Reference (`.env.example`)

Create a root `.env` file for local development or deploy configurations:

```env
# ==============================================
# ENVIRONMENT PROFILE
# ==============================================
SPRING_PROFILES_ACTIVE=dev

# ==============================================
# SUPABASE PROJECT CREDENTIALS
# ==============================================
SUPABASE_PROJECT_REF=your-project-ref
SUPABASE_URL=https://your-project-ref.supabase.co
SUPABASE_ANON_KEY=eyJhbGciOi...
SUPABASE_SERVICE_ROLE_KEY=eyJhbGciOi...

# ==============================================
# SUPABASE POSTGRESQL CONNECTION (SPRING BOOT)
# ==============================================
# Format: aws-0-[region].pooler.supabase.com:5432
SUPABASE_DB_HOST=aws-0-ap-southeast-1.pooler.supabase.com
SUPABASE_DB_PORT=5432
SUPABASE_DB_NAME=postgres
SUPABASE_DB_USER=postgres.your-project-ref
SUPABASE_DB_PASSWORD=your-secure-database-password

# ==============================================
# SECURITY CONFIGURATION
# ==============================================
# Options: 'dev-basic' (local offline) or 'supabase-jwt' (connected)
APP_SECURITY_MODE=supabase-jwt
```

---

## 8. Verification & Sanity Checklist

Before deploying or submitting PRs:
* [ ] Database connection succeeds with `sslmode=require`.
* [ ] Flyway runs all migrations (`V1__...`) without table collisions.
* [ ] Scalar API docs accessible at `http://localhost:8080/scalar`.
* [ ] With `app.security.mode=supabase-jwt`, an unauthenticated call to `/api/v1/*` returns `401 Unauthorized` (`ApiException`).
* [ ] Calling `/api/v1/*` with a valid Supabase token returns `200 OK` and correctly resolves `@AuthenticationPrincipal Jwt`.
* [ ] Admin endpoints reject tokens lacking the `ROLE_ADMIN` authority with `403 Forbidden`.
