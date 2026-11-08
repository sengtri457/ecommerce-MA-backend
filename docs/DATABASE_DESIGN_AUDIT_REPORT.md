# Senior Database Architecture Audit & Optimization Report

**Target Document**: [`ecommerce-MA-backend/docs/DATABASE_CANONICAL_SCHEMA.md`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/docs/DATABASE_CANONICAL_SCHEMA.md) & [`DATABASE_DESIGN_AND_ERD.md`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/docs/DATABASE_DESIGN_AND_ERD.md)  
**Database Engine**: PostgreSQL 16+ with PostGIS 3.4 & pg_trgm  
**Auditor**: Senior Principal Database Architect  
**Evaluation Status**: **Well-Architected Foundations with 5 Critical Structural Gaps**

---

## 1. Executive Architecture Scorecard

| Domain | Rating | Verdict |
| :--- | :---: | :--- |
| **Normalization & 3NF Structure** | **9.5 / 10** | Excellent separation of concerns across Identity, Taxonomy, Catalog, Cart, and Orders. |
| **Auditability & Financial Immutability** | **9.5 / 10** | Textbook implementation of snapshot columns (`snapshot_unit_price`, `snapshot_title`) in `order_items` and state history. |
| **Geospatial & Telemetry Design** | **9.0 / 10** | Proper use of PostGIS WGS84 coordinates and GIST indexes. |
| **Catalog Soft Deletion & Archiving** | **4.0 / 10** | ⚠️ **Critical Gap**: No `is_active` or `deleted_at` on products or variants. Hard deletes will crash historical foreign keys. |
| **Admin Portal Schema Parity** | **5.0 / 10** | ⚠️ **Critical Gap**: Missing `api_keys`, `webhooks`, and `store_settings` tables required by the Admin Portal. |
| **Stock Lock & Expiration Lifecycle** | **6.5 / 10** | ⚠️ **Risk**: Unpaid Bakong KHQR orders hold stock indefinitely unless auto-released by a scheduled cron trigger. |
| **Primary Key Uniformity** | **7.5 / 10** | Hybrid `SERIAL` + `UUID` works for mobile backwards compatibility, but introduces query impedance for the Admin Portal. |

---

## 2. The 5 Critical Schema Gaps & How to Fix Them

### Gap 1: No Soft Deletion / Active Flags on Catalog (`products` & `product_variants`)

#### The Problem
In [`DATABASE_CANONICAL_SCHEMA.md`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/docs/DATABASE_CANONICAL_SCHEMA.md#L480-L545), `order_items` references `product_variants(id)`:
```sql
order_items.variant_id UUID NOT NULL REFERENCES product_variants(id)
```
If an admin discontinues a dress or removes a size in the Admin Portal, performing an `UPDATE/DELETE` without soft deletion leads to:
1. `DELETE FROM product_variants`: **Fails with Foreign Key Violation (`23503`)** because past customers bought that SKU.
2. If forced with `ON DELETE CASCADE`, **past financial records and invoice item details are permanently deleted**!
3. Furthermore, there is no way for a merchant to draft a product privately before publishing it.

#### The Fix
Add `is_active` (boolean) and `deleted_at` (timestamptz) to both `products` and `product_variants`:

```sql
-- Add to products
ALTER TABLE products 
  ADD COLUMN is_active BOOLEAN NOT NULL DEFAULT TRUE,
  ADD COLUMN deleted_at TIMESTAMPTZ;

-- Add to product_variants
ALTER TABLE product_variants 
  ADD COLUMN is_active BOOLEAN NOT NULL DEFAULT TRUE,
  ADD COLUMN deleted_at TIMESTAMPTZ;

-- Performance index: Frontends only query active, non-deleted items
CREATE INDEX idx_products_active ON products(subcategory_id) 
  WHERE is_active = TRUE AND deleted_at IS NULL;
```

---

### Gap 2: Missing Tables for Admin Portal Settings (`api_keys`, `webhooks`, `store_settings`)

#### The Problem
The [`ecommerce-MA-admin-portal`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-admin-portal) implements full UI modules for:
1. **Store Profile** ([`settings.api.ts`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-admin-portal/src/app/api/settings.api.ts#L46-L53)): Store name, currency, tax ID, support email.
2. **API Keys** ([`settings.api.ts`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-admin-portal/src/app/api/settings.api.ts#L55-L77)): Key creation, hashing, permission scopes, secret revealing, revocation.
3. **Webhooks** ([`settings.api.ts`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-admin-portal/src/app/api/settings.api.ts#L79-L101)): Endpoint URL, subscribed events (`order.paid`, `inventory.low`), secret verification, delivery success logs.

None of these tables exist in `DATABASE_CANONICAL_SCHEMA.md`.

#### The Fix
Add these 3 administrative tables to the canonical schema:

```sql
-- 1. STORE PROFILE SETTINGS (Single-row configuration)
CREATE TABLE store_settings (
    id                     UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    store_name             VARCHAR(100) NOT NULL DEFAULT 'MA Atelier',
    support_email          VARCHAR(150) NOT NULL DEFAULT 'contact@ma-atelier.com',
    support_phone          VARCHAR(30)  NOT NULL DEFAULT '+855 23 999 888',
    currency               VARCHAR(3)   NOT NULL DEFAULT 'USD',
    exchange_rate_khr      NUMERIC(8,2) NOT NULL DEFAULT 4100.00,
    vat_number             VARCHAR(50),
    auto_assign_couriers   BOOLEAN      NOT NULL DEFAULT TRUE,
    updated_at             TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- 2. API KEYS (For third-party ERP / external integrations)
CREATE TABLE api_keys (
    id             UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name           VARCHAR(100) NOT NULL,
    prefix         VARCHAR(12)  NOT NULL,                        -- e.g. 'ma_live_a1b2'
    secret_hash    VARCHAR(255) NOT NULL,                        -- Argon2 / BCrypt hash of secret
    scopes         VARCHAR(50)[] NOT NULL DEFAULT '{"READ_ORDERS"}',
    created_by     UUID         NOT NULL REFERENCES users(id),
    expires_at     TIMESTAMPTZ,
    last_used_at   TIMESTAMPTZ,
    revoked_at     TIMESTAMPTZ,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_api_keys_lookup ON api_keys(prefix) WHERE revoked_at IS NULL;

-- 3. WEBHOOK SUBSCRIPTIONS (For outbound event delivery)
CREATE TABLE webhook_subscriptions (
    id             UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    target_url     TEXT         NOT NULL,
    description    VARCHAR(255),
    secret_key     VARCHAR(64)  NOT NULL,                        -- HMAC signing key
    subscribed_events VARCHAR(50)[] NOT NULL,                    -- e.g. {'order.paid', 'order.delivered'}
    is_active      BOOLEAN      NOT NULL DEFAULT TRUE,
    failure_count  INT          NOT NULL DEFAULT 0,
    last_dispatched_at TIMESTAMPTZ,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
```

---

### Gap 3: Stock Reservation & KHQR Expiration Deadlock

#### The Problem
In Cambodian payment workflows, when an order is created with `payment_method = 'BAKONG_KHQR'`:
1. The status is `PAYMENT_PENDING`.
2. A dynamic KHQR string is generated with a 15-minute expiration (`khqr_expires_at = NOW() + INTERVAL '15 minutes'`).
3. To prevent overselling, the backend locks and decrements `product_variants.stock_quantity`.

**The Vulnerability**: If the customer abandons the checkout, closes the app, or payment fails, the stock remains locked and unavailable to other customers forever, because there is no automated trigger or scheduled worker to return uncompleted `PAYMENT_PENDING` items back to inventory.

#### The Fix
1. Add an inventory release function in PostgreSQL:
```sql
CREATE OR REPLACE FUNCTION fn_release_expired_khqr_orders()
RETURNS INT AS $$
DECLARE
    expired_order RECORD;
    item RECORD;
    released_count INT := 0;
BEGIN
    FOR expired_order IN 
        SELECT id FROM orders 
        WHERE status = 'PAYMENT_PENDING' 
          AND khqr_expires_at IS NOT NULL 
          AND khqr_expires_at < NOW()
        FOR UPDATE SKIP LOCKED
    LOOP
        -- Restock all items
        FOR item IN SELECT variant_id, quantity FROM order_items WHERE order_id = expired_order.id LOOP
            UPDATE product_variants 
            SET stock_quantity = stock_quantity + item.quantity 
            WHERE id = item.variant_id;
        END LOOP;

        -- Transition order to CANCELLED
        UPDATE orders 
        SET status = 'CANCELLED', updated_at = NOW() 
        WHERE id = expired_order.id;

        INSERT INTO order_status_history (order_id, from_status, to_status, note)
        VALUES (expired_order.id, 'PAYMENT_PENDING', 'CANCELLED', 'Auto-cancelled: Bakong KHQR expired');

        released_count := released_count + 1;
    END LOOP;

    RETURN released_count;
END;
$$ LANGUAGE plpgsql;
```
2. Schedule this function every 60 seconds using `pg_cron` or Spring Boot `@Scheduled(fixedRate = 60000)`.

---

### Gap 4: PostGIS SRID 4326 Units Trap (Degrees vs. Meters)

#### The Problem
In [`DATABASE_CANONICAL_SCHEMA.md`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/docs/DATABASE_CANONICAL_SCHEMA.md#L377), locations are declared as:
```sql
GEOMETRY(Point, 4326)
```
In PostGIS, `GEOMETRY` with SRID 4326 operates on a spatial grid where coordinates are **decimal degrees**, not meters!
If an engineer writes:
```sql
-- ⚠️ WRONG: Searches a radius of 5000 DEGREES (wraps around Earth multiple times!)
SELECT * FROM courier_profiles 
WHERE ST_DWithin(current_location, ST_SetSRID(ST_MakePoint(104.92, 11.55), 4326), 5000);
```
In degree space, 5000 is equivalent to ~555,000 km!

#### The Fix
Always cast to `geography` when calculating real-world distances in meters:
```sql
-- ✅ CORRECT: Cast to GEOGRAPHY to evaluate distance in real meters (e.g. 5,000 meters = 5km)
SELECT user_id, 
       ST_Distance(current_location::geography, target_pt::geography) AS distance_meters
FROM courier_profiles
WHERE is_online = TRUE 
  AND ST_DWithin(current_location::geography, target_pt::geography, 5000);
```
Or declare the column as `GEOGRAPHY(Point, 4326)` directly, which automatically calculates in meters and handles Earth curvature.

---

### Gap 5: Promotion Engine Cap & Per-Customer Fraud Safeguard

#### The Problem
In [`DATABASE_CANONICAL_SCHEMA.md`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/docs/DATABASE_CANONICAL_SCHEMA.md#L632), the `promotions` table defines:
```sql
discount_type    VARCHAR(20) NOT NULL, -- 'PERCENTAGE' | 'FIXED_AMOUNT'
discount_value   NUMERIC(10,2) NOT NULL,
min_order_amount NUMERIC(10,2) NOT NULL DEFAULT 0.00,
max_usage        INT,
```
**Two Serious Business Flaws**:
1. **No Maximum Discount Cap for Percentages**: If a customer applies a `20% OFF` coupon to a $5,000 luxury order, the discount is $1,000! Real-world stores require `max_discount_amount NUMERIC(10,2)` (e.g., "20% off, up to $50").
2. **No Per-User Limit**: `max_usage` tracks the global usage across all users. Without a `max_usage_per_user` check, a single customer or bot can consume all 1,000 coupons on repeated transactions.

#### The Fix
```sql
ALTER TABLE promotions
  ADD COLUMN max_discount_amount NUMERIC(10,2), -- NULL = uncapped
  ADD COLUMN max_usage_per_user  INT NOT NULL DEFAULT 1;

-- Track per-user usage
CREATE TABLE promotion_usages (
    id           UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    promotion_id UUID NOT NULL REFERENCES promotions(id) ON DELETE CASCADE,
    user_id      UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    order_id     UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    used_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(promotion_id, user_id, order_id)
);

CREATE INDEX idx_promo_usages_user ON promotion_usages(promotion_id, user_id);
```

---

## 3. High-Traffic Performance Optimizations

### 3.1 Composite Indexes for Shopping Bag
When a customer views their cart, the query filters by `user_id` and often joins on `is_selected`:
```sql
CREATE INDEX idx_cart_items_user_selected ON user_cart_items(user_id, is_selected) 
  INCLUDE (variant_id, quantity);
```
Using PostgreSQL `INCLUDE` allows **Index-Only Scans** without visiting heap pages.

### 3.2 Product Rating Trigger Concurrency Optimization
In [`fn_sync_product_rating()`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/docs/DATABASE_CANONICAL_SCHEMA.md#L834), running an aggregate `ROUND(AVG(rating), 1)` on every review insert locks the `products` row:
- If a product has 0 reviews (e.g. all reviews were deleted), `COALESCE(..., 5.0)` sets the rating to `5.0`. A brand-new product with 0 reviews should have a rating of `0.0` or `NULL`, not a fake `5.0`.
- Update the fallback logic:
```sql
UPDATE products
SET rating       = COALESCE((SELECT ROUND(AVG(rating)::numeric, 1) FROM product_reviews WHERE product_id = target_product_id), 0.0),
    review_count = (SELECT COUNT(*) FROM product_reviews WHERE product_id = target_product_id),
    updated_at   = NOW()
WHERE id = target_product_id;
```

---

## 4. Complete Audit Action Plan & SQL Migration

A dedicated migration file [`V1_1__database_audit_fixes.sql`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/docs/V1_1__database_audit_fixes.sql) should be placed in your Flyway migration directory to apply all above improvements to the database.
