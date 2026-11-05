# 🏛️ MA E-Commerce — Core Backend API

> **Enterprise Modular Monolith for High-Fashion Mobile E-Commerce**\
> Powered by **Spring Boot 3.x (Java 21)**, **PostgreSQL 16 + PostGIS**, **Supabase Auth & Realtime**, and **Bakong KHQR Payments**.

[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3.x-brightgreen.svg?logo=springboot "Spring Boot")](https://spring.io/projects/spring-boot)
[![Java](https://img.shields.io/badge/Java-21%20LTS-orange.svg?logo=openjdk "Java")](https://openjdk.org/)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16%20%2B%20PostGIS-blue.svg?logo=postgresql "PostgreSQL")](https://www.postgresql.org/)
[![Supabase](https://img.shields.io/badge/Supabase-Auth%20%26%20Realtime-3ECF8E.svg?logo=supabase "Supabase")](https://supabase.com/)
[![Bakong KHQR](https://img.shields.io/badge/Payment-Bakong%20KHQR%20\(NBC\)-red.svg "Bakong KHQR")](https://bakong.nbc.gov.kh/)
[![License](https://img.shields.io/badge/License-MIT-purple.svg "License")](LICENSE)

***

## 📖 Overview

This repository houses the core business engine for the **MA Luxury E-Commerce** platform (supporting both the **Flutter Mobile App** and the **React 19 Admin Dashboard**).

Engineered as a high-performance **Modular Monolith**, the system decouples complex distributed concerns by delegating identity and high-frequency WebSocket streams to **Supabase**, allowing Spring Boot to focus on bulletproof transactional integrity, concurrency locking, and geospatial dispatching.

***

## ⚡ Key Architectural Features

### 1. Decoupled "Dual-Power" Security

* **OAuth2 Resource Server**: Spring Security validates incoming Supabase-issued RS256/HS256 JWTs via public key / JWKS.
* **Role-Based Access Control (RBAC)**: Enforces method-level security (`@PreAuthorize("hasRole('ADMIN')")`, `hasRole('COURIER')`, `hasRole('CUSTOMER')`).
* **Zero Password Storage**: User authentication, social logins, and OTP are delegated to Supabase, eliminating password hashing overhead.

### 2. Bakong KHQR Payment Engine (National Bank of Cambodia)

* **EMVCo Dynamic QR Generation**: Generates compliant dynamic KHQR payloads on checkout with CRC-16 checksums.
* **Dual Currency**: Native support for **USD** and **KHR** with automated exchange rate conversion.
* **Real-Time Payment Confirmation**: Broadcasts payment events over **Supabase Realtime WebSockets** in under 50ms upon bank confirmation, instantly transitioning the mobile client.
* **University Defense Simulator**: Includes an automated simulator endpoint (`POST /api/v1/test/simulate-bakong-payment/{orderId}`) for 100% fail-proof live grading demonstrations without requiring a live bank server.

### 3. Concurrency & Flash-Sale Stock Protection

* **Pessimistic Row-Level Locking (`SELECT ... FOR UPDATE`)**: Guarantees zero race conditions or overselling when concurrent users purchase the last luxury SKU simultaneously.
* **Database Invariant Check**: `CHECK (stock_quantity >= 0)` enforced at the PostgreSQL engine level.

### 4. PostGIS Geospatial Fleet Tracking & Courier Dispatch

* **Spatial Proximity Matching**: Matches available couriers to ready packages using PostGIS `ST_DWithin` and spatial `GIST` indexes.
* **Checkpoint Telemetry Logging**: Stores 30-second audit checkpoints (`location`, `bearing`, `speed`, `accuracy`) in PostgreSQL while high-frequency live motion streams directly via WebSockets.

### 5. Normalized 3-Tier Luxury Catalog

* Strict separation between display products and purchasable variants:\
  `Departments` $\rightarrow$ `Categories` $\rightarrow$ `Subcategories` $\rightarrow$ `Products` $\rightarrow$ `Product Variants (SKUs: Color + Size)`.
* Trigram fuzzy search (`pg_trgm`) for typo-tolerant product lookups.

***

## 🛠️ System Architecture Diagram

```mermaid
flowchart TD
    subgraph Clients ["Client Platforms"]
        Flutter["Flutter Mobile App (Customer & Courier)"]
        ReactAdmin["React 19 (TSX) Admin Dashboard"]
    end

    subgraph SupabaseCloud ["Identity & Realtime Hub (Supabase)"]
        SupaAuth["Supabase Auth (OIDC / JWT)"]
        SupaRT["Supabase Realtime (WebSocket Broadcast)"]
        SupaStorage["Supabase Storage (Product Media CDN)"]
    end

    subgraph SpringBootCore ["Core Backend (Spring Boot 3.x Modular Monolith)"]
        Security["Spring Security (Supabase JWT Validator)"]
        CatalogMod["📦 Catalog & Inventory Module"]
        OrderMod["📦 Order & State Machine Module"]
        PaymentMod["📦 Bakong KHQR Payment Module"]
        DispatchMod["📦 PostGIS Dispatch & Telemetry Module"]
    end

    subgraph Persistence ["Data Tier"]
        Postgres[("PostgreSQL 16 + PostGIS")]
    end

    %% Client Auth
    Flutter & ReactAdmin -->|1. Sign in / Obtain JWT| SupaAuth
    
    %% API Requests
    Flutter & ReactAdmin -->|2. Bearer JWT API Calls| Security
    Security --> CatalogMod & OrderMod & PaymentMod & DispatchMod

    %% Persistence
    CatalogMod & OrderMod & PaymentMod & DispatchMod --> Postgres

    %% Realtime Streams
    Flutter -->|3. Live Courier GPS Stream| SupaRT
    PaymentMod -->|4. Broadcast Payment Confirmed (Sub-50ms)| SupaRT
    SupaRT -->|5. Realtime Socket Events| Flutter & ReactAdmin
```

***

## 🗄️ Database Entity Relationship (20 Canonical Tables)

The database runs on PostgreSQL 16 with `postgis`, `uuid-ossp`, and `pg_trgm` extensions enabled.

* **Identity**: `users`, `user_addresses`, `user_payment_methods`, `courier_profiles`
* **Catalog**: `departments`, `categories`, `subcategories`, `products`, `product_images`, `product_variants`, `product_reviews`
* **Commerce**: `user_cart_items`, `user_wishlist`, `promotions`
* **Orders & Tracking**: `orders`, `order_items`, `order_status_history`, `warehouses`, `delivery_tracking_logs`
* **CMS**: `home_banners`

***

## 🚀 Getting Started

### Prerequisites

* **Java 21 LTS** (OpenJDK / Eclipse Temurin)
* **Maven 3.9+** (or use included `./mvnw`)
* **Docker & Docker Compose** (for running local PostgreSQL + PostGIS)
* A free **[Supabase](https://supabase.com)** account (or local Supabase CLI)

***

### 1. Clone the Repository

```Shell
git clone https://github.com/your-username/ma-ecommerce-backend.git
cd ma-ecommerce-backend
```

