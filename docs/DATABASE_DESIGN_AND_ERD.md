# MA E-Commerce: Database Design & Domain Model Specification
**Database Engine**: PostgreSQL 16+ with PostGIS 3.4 & pg_trgm Extensions  
**Architecture**: 3NF Normalized Domain Model + High-Performance Materialized Caches  
**Authoritative DDL Source**: [`DATABASE_CANONICAL_SCHEMA.md`](DATABASE_CANONICAL_SCHEMA.md)

> [!IMPORTANT]
> All SQL DDL, column types, constraints, indexes, and triggers are authoritatively defined in **[`DATABASE_CANONICAL_SCHEMA.md`](DATABASE_CANONICAL_SCHEMA.md)**.  
> This document explains the high-level domain design, business rationale, and architectural invariants.

---

## 1. Complete Domain Model & Entity Relationships

```mermaid
erDiagram
    users ||--o{ user_addresses : "has"
    users ||--o{ user_payment_methods : "stores"
    users ||--o| courier_profiles : "extends (1:1)"
    users ||--o{ user_cart_items : "holds"
    users ||--o{ user_wishlist : "saves"
    users ||--o{ orders : "places (customer)"
    users ||--o{ product_reviews : "writes"

    departments ||--o{ categories : "contains"
    categories ||--o{ subcategories : "contains"
    subcategories ||--o{ products : "classifies"

    products ||--o{ product_images : "gallery"
    products ||--o{ product_variants : "SKUs"
    products ||--o{ product_reviews : "receives"

    product_variants ||--o{ user_cart_items : "added to"
    product_variants ||--o{ order_items : "purchased as"

    warehouses ||--o{ orders : "ships from"
    courier_profiles ||--o{ orders : "delivers"
    promotions ||--o{ orders : "discounts"

    orders ||--o{ order_items : "contains"
    orders ||--o{ order_status_history : "audit trail"
    orders ||--o{ delivery_tracking_logs : "GPS breadcrumbs"
```

---

## 2. Core Business Domains & Architectural Rationale

### 2.1 Identity & Access Domain
- **Supabase Bridge Pattern**: `users.id` directly mirrors `auth.users.id` (UUID). Password hashing, email verification, OAuth2, and social sessions are delegated to Supabase Auth.
- **Single Source of Truth**: The `public.users` table stores application-specific customer profiles, role assignments (`ROLE_CUSTOMER`, `ROLE_COURIER`, `ROLE_ADMIN`), loyalty tiers (`Member`, `Gold`, `VIP`), and active status.
- **Courier Profile 1:1 Extension**: Courier-specific attributes (vehicle type, plate number, online toggle, real-time location, rating) live in `courier_profiles`, preventing the `users` table from becoming cluttered.
- **Tokenized Payment References**: `user_payment_methods` stores only gateway card tokens, brand, last 4 digits, and expiry date. Raw PAN/CVV are never persisted.

### 2.2 Taxonomy & Luxury Catalog Domain (Normalized 3-Tier Hierarchy)
- **Hierarchy**: `departments` $\rightarrow$ `categories` $\rightarrow$ `subcategories` $\rightarrow$ `products`.
  - Maps 1:1 with Flutter's `DepartmentTaxonomy`, `CategoryItem`, and `Subcategory` classes.
  - Category renaming operates on a single row without requiring cascade updates on millions of product rows.
- **Editorial Product vs. Purchasable SKU**:
  - `products` stores brand, title, description, material, care instructions, and base pricing.
  - `product_variants` represents buyable physical combinations (**Color Name + Color Hex + Size**). Each variant holds a unique `sku` and its own `stock_quantity`.
  - Supports color swatches directly in Flutter (`color_hex`) and flexible sizing (`XS`, `S`, `M`, `L`, `XL`, `One Size`).

### 2.3 Intentional Denormalizations (With Automated Invariant Guarantees)
1. **Catalog Aggregates (`products.rating` & `products.review_count`)**:
   - Stored directly on `products` to enable sub-millisecond catalog queries, sorting, and pagination.
   - Kept 100% synchronized via the PostgreSQL trigger `trg_sync_product_rating` firing on any change in `product_reviews`.
2. **Discount Percent (`products.discount_percent`)**:
   - Materialized for instant banner badges ("-20% OFF") without runtime division. Enforced within range `[0, 100]`.

### 2.4 Shopping Bag & Wishlist Domain
- **Server-Side Bag Synchronization**: `user_cart_items` references `variant_id`, allowing a customer to add a specific size/color combination on mobile and see it immediately reflected on web.
- **Dynamic Price Evaluation**: The cart stores *only* `variant_id` and `quantity`. Prices are resolved at display time from the product table so that flash sales and price corrections take effect instantly in the bag.

### 2.5 Orders & Financial Immutability Pattern
- **Price & Metadata Freeze**: When an order is placed, `order_items` captures a permanent snapshot:
  - `snapshot_title`, `snapshot_brand`, `snapshot_color`, `snapshot_size`, `snapshot_unit_price`, `snapshot_image_url`.
  - Future catalog updates, product deletions, or brand rebranding cannot alter financial historical records.
- **Order Lifecycle State Machine**: Enforced via PostgreSQL `order_status_enum`:
  - `PAYMENT_PENDING` $\rightarrow$ `PAID` $\rightarrow$ `PROCESSING` $\rightarrow$ `READY_FOR_PICKUP` $\rightarrow$ `DISPATCHED` $\rightarrow$ `OUT_FOR_DELIVERY` $\rightarrow$ `DELIVERED`.
  - Every transition generates an immutable record in `order_status_history` with the timestamp and author ID.

### 2.6 Geospatial Fulfillment & Real-Time Telemetry Domain
- **Origins & Destinations**:
  - `orders.pickup_location`: Populated from `warehouses.location` (`Point(lng, lat)`).
  - `orders.destination_location`: Snapshotted from `user_addresses.location`.
- **Driver Matching via PostGIS**:
  - Fast proximity queries using `ST_DWithin` and spatial `GIST` indexes to match available drivers to ready orders.
- **Telemetry Tiering**:
  - Sub-second live motion is broadcast over **Supabase Realtime WebSockets** (direct to mobile and admin).
  - High-value 30-second audit checkpoints are inserted into `delivery_tracking_logs` using canonical fields: `location`, `bearing`, `speed`, `accuracy`.

---

## 3. Concurrency & High-Traffic Stock Protection

```mermaid
sequenceDiagram
    autonumber
    actor C1 as Customer A (Checkout)
    actor C2 as Customer B (Checkout)
    participant Spring as Spring Boot (@Transactional)
    participant DB as PostgreSQL (product_variants)

    C1->>Spring: Place Order (Variant: Noir-M, Qty: 1)
    C2->>Spring: Place Order (Variant: Noir-M, Qty: 1)
    
    Spring->>DB: SELECT * FROM product_variants WHERE id = 'xyz' FOR UPDATE
    Note over DB: Locks row 'xyz' for Customer A.<br/>Customer B thread waits.
    
    Spring->>DB: UPDATE product_variants SET stock_quantity = stock_quantity - 1
    Spring->>DB: INSERT INTO orders & order_items
    Spring-->>C1: Order Confirmed
    Note over DB: Lock released for Customer A.
    
    Note over DB: Customer B acquires lock.<br/>stock_quantity is now 0.<br/>CHECK (stock_quantity >= 0) enforced.
    Spring-->>C2: Error: Insufficient Stock
```

---

## 4. Canonical Reference

For exact DDL statements, indexes, triggers, and foreign key definitions, see:
📄 [**`DATABASE_CANONICAL_SCHEMA.md`**](file:///d:/Sv23/Flutter/MA/ecormmerce_ma/docs/DATABASE_CANONICAL_SCHEMA.md)
