# MA E-Commerce: Canonical Database Schema (Single Source of Truth)
**Engine**: PostgreSQL 16+ with PostGIS 3.4, pg_trgm, uuid-ossp  
**Normalization**: 3NF (with documented intentional denormalizations for performance)  
**Last Audited**: 2026-11-05

> [!IMPORTANT]
> This is the **single authoritative schema** for the MA E-Commerce platform.  
> All other documents (`API_CONTRACT`, `DATABASE_DESIGN_AND_ERD`, `BACKEND_ARCHITECTURE`) **reference** this file.  
> Do not define table DDL elsewhere.

---

## 1. Extensions & Prerequisites

```sql
-- Required PostgreSQL extensions
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";   -- UUID v4 generation
CREATE EXTENSION IF NOT EXISTS "postgis";     -- Spatial geometry (Point, distance, geofencing)
CREATE EXTENSION IF NOT EXISTS "pg_trgm";     -- Trigram fuzzy full-text search
```

---

## 2. Entity-Relationship Diagram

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

    users {
        uuid id PK
        varchar email UK
        varchar full_name
        varchar phone_number
        text avatar_url
        varchar tier
        varchar role
        boolean is_active
        timestamptz created_at
        timestamptz updated_at
    }

    departments {
        uuid id PK
        varchar slug UK
        varchar name
        text icon_url
        int display_order
    }

    categories {
        uuid id PK
        uuid department_id FK
        varchar slug UK
        varchar name
        text image_url
        text icon_url
        int display_order
    }

    subcategories {
        uuid id PK
        uuid category_id FK
        varchar slug
        varchar name
        text icon_url
    }

    products {
        serial id PK
        uuid uuid_id UK
        uuid subcategory_id FK
        varchar title
        varchar brand
        text description
        text material
        text care
        numeric base_price
        numeric original_price
        int discount_percent
        numeric rating
        int review_count
        boolean is_new
        boolean is_featured
        timestamptz created_at
        timestamptz updated_at
    }

    product_variants {
        uuid id PK
        int product_id FK
        varchar sku UK
        varchar color_name
        varchar color_hex
        varchar size
        int stock_quantity
        numeric price_override
        timestamptz created_at
    }

    product_images {
        uuid id PK
        int product_id FK
        text image_url
        int display_order
    }

    product_reviews {
        uuid id PK
        int product_id FK
        uuid user_id FK
        numeric rating
        text title
        text comment
        timestamptz created_at
        timestamptz updated_at
    }

    warehouses {
        uuid id PK
        varchar name
        text address
        geometry location
        boolean is_active
    }

    courier_profiles {
        uuid user_id PK_FK
        varchar vehicle_type
        varchar plate_number
        boolean is_online
        geometry current_location
        numeric rating
        int total_deliveries
        timestamptz last_seen_at
    }

    orders {
        uuid id PK
        varchar order_number UK
        uuid customer_id FK
        uuid courier_id FK
        uuid promotion_id FK
        uuid warehouse_id FK
        order_status_enum status
        numeric subtotal
        numeric shipping_fee
        numeric discount_amount
        numeric total_amount
        uuid shipping_address_id FK
        varchar recipient_name
        varchar recipient_phone
        text shipping_street
        varchar shipping_city
        varchar shipping_country
        geometry pickup_location
        geometry destination_location
        varchar payment_method "BAKONG_KHQR, CASH_ON_DELIVERY"
        varchar payment_currency "USD, KHR"
        numeric exchange_rate
        text khqr_string
        varchar khqr_md5
        text khqr_deep_link
        timestamptz khqr_expires_at
        varchar payment_transaction_id
        text notes
        timestamptz dispatched_at
        timestamptz delivered_at
        timestamptz created_at
        timestamptz updated_at
    }

    order_items {
        uuid id PK
        uuid order_id FK
        int product_id FK
        uuid variant_id FK
        varchar snapshot_title
        varchar snapshot_brand
        varchar snapshot_color
        varchar snapshot_size
        numeric snapshot_unit_price
        int quantity
        text snapshot_image_url
    }

    order_status_history {
        uuid id PK
        uuid order_id FK
        varchar from_status
        varchar to_status
        uuid changed_by FK
        text note
        timestamptz changed_at
    }

    delivery_tracking_logs {
        uuid id PK
        uuid order_id FK
        uuid courier_id FK
        geometry location
        float bearing
        float speed
        float accuracy
        timestamptz recorded_at
    }

    promotions {
        uuid id PK
        varchar code UK
        varchar discount_type
        numeric discount_value
        numeric min_order_amount
        int max_usage
        int times_used
        timestamptz starts_at
        timestamptz expires_at
        boolean is_active
    }

    home_banners {
        uuid id PK
        varchar title
        text subtitle
        text image_url
        varchar link_type
        varchar link_target
        int display_order
        boolean is_active
        timestamptz starts_at
        timestamptz expires_at
    }

    user_payment_methods {
        uuid id PK
        uuid user_id FK
        varchar brand
        varchar last4
        varchar expiry
        boolean is_default
        timestamptz created_at
    }

    user_addresses {
        uuid id PK
        uuid user_id FK
        varchar label
        varchar recipient_name
        varchar phone
        text street
        varchar city
        varchar country
        varchar postal_code
        geometry location
        boolean is_default
        timestamptz created_at
    }

    user_cart_items {
        uuid id PK
        uuid user_id FK
        uuid variant_id FK
        int quantity
        boolean is_selected
        timestamptz created_at
        timestamptz updated_at
    }

    user_wishlist {
        uuid user_id PK_FK
        int product_id PK_FK
        timestamptz created_at
    }
```

---

## 3. Order Status Lifecycle

```sql
CREATE TYPE order_status_enum AS ENUM (
    'PAYMENT_PENDING',
    'PAID',
    'PROCESSING',
    'READY_FOR_PICKUP',
    'DISPATCHED',
    'OUT_FOR_DELIVERY',
    'DELIVERED',
    'CANCELLED',
    'REFUNDED'
);
```

```mermaid
stateDiagram-v2
    [*] --> PAYMENT_PENDING : Checkout initiated
    PAYMENT_PENDING --> PAID : Payment webhook confirmed
    PAYMENT_PENDING --> CANCELLED : Timeout / User cancel

    PAID --> PROCESSING : Warehouse acknowledged
    PAID --> CANCELLED : Admin cancel + Refund trigger

    PROCESSING --> READY_FOR_PICKUP : Packaged & labeled
    READY_FOR_PICKUP --> DISPATCHED : Courier assigned & picked up

    DISPATCHED --> OUT_FOR_DELIVERY : Courier en route to customer
    OUT_FOR_DELIVERY --> DELIVERED : Customer confirmation / POD

    DELIVERED --> [*]

    CANCELLED --> REFUNDED : Refund processed via gateway
    REFUNDED --> [*]
```

---

## 4. Complete DDL

### 4.1 Identity & Access

```sql
-- ============================================================================
-- USERS (Bridge with Supabase Auth)
-- Primary Key mirrors Supabase auth.users.id — no custom password storage.
-- ============================================================================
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

-- ============================================================================
-- USER ADDRESSES (Delivery targets with PostGIS spatial coordinates)
-- ============================================================================
CREATE TABLE user_addresses (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id         UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    label           VARCHAR(50)  NOT NULL DEFAULT 'Home',         -- Home | Work | Atelier
    recipient_name  VARCHAR(100),
    phone           VARCHAR(30),
    street          TEXT         NOT NULL,
    city            VARCHAR(100) NOT NULL,
    country         VARCHAR(100) NOT NULL DEFAULT 'Cambodia',
    postal_code     VARCHAR(20),
    location        GEOMETRY(Point, 4326),                        -- PostGIS WGS84 Point(lng, lat)
    is_default      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_user_addresses_user ON user_addresses(user_id);
CREATE INDEX idx_user_addresses_geo  ON user_addresses USING GIST(location);

-- ============================================================================
-- USER PAYMENT METHODS (Tokenized card references — no raw card numbers)
-- ============================================================================
CREATE TABLE user_payment_methods (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id         UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    brand           VARCHAR(30)  NOT NULL,                        -- Visa | Mastercard | Apple Pay
    last4           VARCHAR(4)   NOT NULL,
    expiry          VARCHAR(7)   NOT NULL,                        -- MM/YYYY
    is_default      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_user_payment_methods_user ON user_payment_methods(user_id);

-- ============================================================================
-- COURIER PROFILES (1:1 extension of users for delivery drivers)
-- ============================================================================
CREATE TABLE courier_profiles (
    user_id          UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    vehicle_type     VARCHAR(30)  NOT NULL DEFAULT 'Motorcycle',  -- Motorcycle | Bicycle | Van
    plate_number     VARCHAR(20),
    is_online        BOOLEAN      NOT NULL DEFAULT FALSE,
    current_location GEOMETRY(Point, 4326),                       -- Live GPS position
    rating           NUMERIC(2,1) NOT NULL DEFAULT 5.0,
    total_deliveries INT          NOT NULL DEFAULT 0,
    last_seen_at     TIMESTAMPTZ
);

CREATE INDEX idx_courier_profiles_geo    ON courier_profiles USING GIST(current_location);
CREATE INDEX idx_courier_profiles_online ON courier_profiles(is_online) WHERE is_online = TRUE;
```

---

### 4.2 Product Catalog & Taxonomy (Normalized 3-Tier Hierarchy)

```sql
-- ============================================================================
-- DEPARTMENTS (Top-level: Women, Men, Kids, Accessories)
-- Maps to Flutter DepartmentTaxonomy model
-- ============================================================================
CREATE TABLE departments (
    id            UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    slug          VARCHAR(50) UNIQUE NOT NULL,                    -- 'women', 'men', 'kids', 'accessories'
    name          VARCHAR(100) NOT NULL,                          -- 'Women', 'Men', 'Kids', 'Accessories'
    icon_url      TEXT,
    display_order INT NOT NULL DEFAULT 0
);

-- ============================================================================
-- CATEGORIES (Mid-level: Clothing, Shoes, Bags, Jewelry)
-- Maps to Flutter CategoryItem model
-- ============================================================================
CREATE TABLE categories (
    id             UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    department_id  UUID         NOT NULL REFERENCES departments(id) ON DELETE CASCADE,
    slug           VARCHAR(100) UNIQUE NOT NULL,                  -- 'clothing', 'shoes', 'bags'
    name           VARCHAR(100) NOT NULL,
    image_url      TEXT,
    icon_url       TEXT,
    display_order  INT NOT NULL DEFAULT 0
);

CREATE INDEX idx_categories_dept ON categories(department_id);

-- ============================================================================
-- SUBCATEGORIES (Leaf-level: Coats & Trench, Cashmere Sweaters, Evening Dresses)
-- Maps to Flutter Subcategory model
-- ============================================================================
CREATE TABLE subcategories (
    id            UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    category_id   UUID         NOT NULL REFERENCES categories(id) ON DELETE CASCADE,
    slug          VARCHAR(100) NOT NULL,
    name          VARCHAR(100) NOT NULL,
    icon_url      TEXT,
    UNIQUE(category_id, slug)
);

CREATE INDEX idx_subcategories_cat ON subcategories(category_id);

-- ============================================================================
-- PRODUCTS (Editorial display entity — price, brand, description, material)
--
-- id:       SERIAL (int) — matches Flutter Product.id for backward compatibility.
-- uuid_id:  UUID — used in URL-safe API endpoints and cross-service references.
--
-- INTENTIONAL DENORMALIZATION (3NF exceptions, documented):
--   • discount_percent: Derivable from (original_price - base_price) / original_price * 100.
--     Stored for query performance (avoids runtime calculation on catalog listing).
--     Synced via application-layer validation on INSERT/UPDATE.
--   • rating, review_count: Aggregates of product_reviews table.
--     Stored for sub-millisecond catalog queries.
--     Synced via database trigger on product_reviews INSERT/UPDATE/DELETE.
-- ============================================================================
CREATE TABLE products (
    id               SERIAL PRIMARY KEY,
    uuid_id          UUID         UNIQUE NOT NULL DEFAULT uuid_generate_v4(),
    subcategory_id   UUID         NOT NULL REFERENCES subcategories(id) ON DELETE RESTRICT,
    title            VARCHAR(255) NOT NULL,
    brand            VARCHAR(100) NOT NULL,
    description      TEXT,
    material         TEXT,
    care             TEXT,
    base_price       NUMERIC(10,2) NOT NULL,                      -- Current selling price
    original_price   NUMERIC(10,2) NOT NULL,                      -- Price before discount
    discount_percent INT          NOT NULL DEFAULT 0,              -- Materialized cache (see note above)
    rating           NUMERIC(2,1) NOT NULL DEFAULT 5.0,           -- Materialized cache (see note above)
    review_count     INT          NOT NULL DEFAULT 0,              -- Materialized cache (see note above)
    is_new           BOOLEAN      NOT NULL DEFAULT FALSE,
    is_featured      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_base_price_positive     CHECK (base_price > 0),
    CONSTRAINT chk_original_price_positive CHECK (original_price > 0),
    CONSTRAINT chk_discount_percent_range  CHECK (discount_percent >= 0 AND discount_percent <= 100),
    CONSTRAINT chk_rating_range            CHECK (rating >= 0.0 AND rating <= 5.0)
);

CREATE INDEX idx_products_subcategory    ON products(subcategory_id);
CREATE INDEX idx_products_brand          ON products(brand);
CREATE INDEX idx_products_featured       ON products(is_featured) WHERE is_featured = TRUE;
CREATE INDEX idx_products_title_trgm     ON products USING GIN(title gin_trgm_ops);   -- Fuzzy search
CREATE INDEX idx_products_brand_trgm     ON products USING GIN(brand gin_trgm_ops);   -- Fuzzy search

-- ============================================================================
-- PRODUCT IMAGES (Gallery — multiple images per product, ordered)
-- ============================================================================
CREATE TABLE product_images (
    id            UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    product_id    INT  NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    image_url     TEXT NOT NULL,
    display_order INT  NOT NULL DEFAULT 0
);

CREATE INDEX idx_product_images_product ON product_images(product_id);

-- ============================================================================
-- PRODUCT VARIANTS (Purchasable SKUs: Color × Size matrix)
--
-- Each variant represents a unique buyable combination:
--   e.g. "Noir / Size M" → SKU: MA-COAT-NOIR-M, stock: 12
--        "Oatmeal / Size L" → SKU: MA-COAT-OAT-L, stock: 5
-- ============================================================================
CREATE TABLE product_variants (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    product_id      INT          NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    sku             VARCHAR(64)  UNIQUE NOT NULL,                  -- e.g. 'MA-COAT-NOIR-M'
    color_name      VARCHAR(50)  NOT NULL,                        -- e.g. 'Noir'
    color_hex       VARCHAR(7)   NOT NULL,                        -- e.g. '#111111'
    size            VARCHAR(20)  NOT NULL,                        -- e.g. 'XS', 'S', 'M', 'L', 'XL', 'One Size'
    stock_quantity  INT          NOT NULL DEFAULT 0,
    price_override  NUMERIC(10,2),                                -- NULL = use products.base_price
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_stock_non_negative CHECK (stock_quantity >= 0),
    UNIQUE(product_id, color_name, size)                          -- Enforces one variant per color+size per product
);

CREATE INDEX idx_variants_product ON product_variants(product_id);
CREATE INDEX idx_variants_sku     ON product_variants(sku);

-- ============================================================================
-- PRODUCT REVIEWS (Source of truth for rating & review_count aggregates)
-- ============================================================================
CREATE TABLE product_reviews (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    product_id  INT          NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    user_id     UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    rating      NUMERIC(2,1) NOT NULL,
    title       VARCHAR(255),
    comment     TEXT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_review_rating_range CHECK (rating >= 1.0 AND rating <= 5.0),
    UNIQUE(product_id, user_id)                                   -- One review per user per product
);

CREATE INDEX idx_product_reviews_product ON product_reviews(product_id);
CREATE INDEX idx_product_reviews_user    ON product_reviews(user_id);
```

---

### 4.3 Shopping Bag & Wishlist

```sql
-- ============================================================================
-- USER CART ITEMS (Server-synced shopping bag — references variant, not product)
--
-- Prices are NOT stored here. They are resolved at render time by joining
-- product_variants → products to get the current price.
-- This ensures the cart always reflects the latest pricing.
-- Price snapshot only occurs at ORDER creation time (in order_items).
-- ============================================================================
CREATE TABLE user_cart_items (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id     UUID    NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    variant_id  UUID    NOT NULL REFERENCES product_variants(id) ON DELETE CASCADE,
    quantity    INT     NOT NULL DEFAULT 1,
    is_selected BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_cart_quantity_positive CHECK (quantity > 0),
    UNIQUE(user_id, variant_id)                                   -- One entry per user+variant combination
);

CREATE INDEX idx_cart_items_user ON user_cart_items(user_id);

-- ============================================================================
-- USER WISHLIST (Many-to-many: user saves products)
-- ============================================================================
CREATE TABLE user_wishlist (
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    product_id  INT  NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    PRIMARY KEY(user_id, product_id)
);
```

---

### 4.4 Warehouses & Promotions

```sql
-- ============================================================================
-- WAREHOUSES (Store/fulfillment center origins for pickup_location)
-- ============================================================================
CREATE TABLE warehouses (
    id        UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name      VARCHAR(100) NOT NULL,
    address   TEXT         NOT NULL,
    city      VARCHAR(100) NOT NULL,
    country   VARCHAR(100) NOT NULL DEFAULT 'Cambodia',
    location  GEOMETRY(Point, 4326) NOT NULL,                     -- PostGIS pickup coordinate
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE INDEX idx_warehouses_geo ON warehouses USING GIST(location);

-- ============================================================================
-- PROMOTIONS (Coupon / voucher engine)
-- ============================================================================
CREATE TABLE promotions (
    id               UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    code             VARCHAR(50) UNIQUE NOT NULL,                 -- 'WELCOME10', 'SUMMER20', 'VIP10'
    discount_type    VARCHAR(20) NOT NULL,                        -- 'PERCENTAGE' | 'FIXED_AMOUNT'
    discount_value   NUMERIC(10,2) NOT NULL,                      -- 10.00 (= 10%) or 50.00 (= $50)
    min_order_amount NUMERIC(10,2) NOT NULL DEFAULT 0.00,         -- Minimum cart subtotal to apply
    max_usage        INT,                                         -- NULL = unlimited
    times_used       INT NOT NULL DEFAULT 0,
    starts_at        TIMESTAMPTZ,
    expires_at       TIMESTAMPTZ,
    is_active        BOOLEAN NOT NULL DEFAULT TRUE,

    CONSTRAINT chk_discount_value_positive CHECK (discount_value > 0),
    CONSTRAINT chk_discount_type_valid     CHECK (discount_type IN ('PERCENTAGE', 'FIXED_AMOUNT'))
);
```

---

### 4.5 Orders, Fulfillment & Payments

```sql
-- ============================================================================
-- ORDERS (Core transactional entity — ACID-protected)
--
-- Shipping address fields are SNAPSHOTTED from user_addresses at order time.
-- shipping_address_id is kept for traceability but the address text fields
-- are the immutable record (user may edit/delete their address later).
--
-- pickup_location:      Copied from warehouses.location at dispatch time.
-- destination_location: Copied from user_addresses.location at order time.
-- ============================================================================
CREATE TABLE orders (
    id                       UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    order_number             VARCHAR(32) UNIQUE NOT NULL,          -- 'MA-20261104-XXXX'
    customer_id              UUID NOT NULL REFERENCES users(id),
    courier_id               UUID REFERENCES users(id),            -- NULL until assigned
    promotion_id             UUID REFERENCES promotions(id),       -- NULL if no coupon applied
    warehouse_id             UUID REFERENCES warehouses(id),       -- Fulfillment origin

    status                   order_status_enum NOT NULL DEFAULT 'PAYMENT_PENDING',

    -- Pricing (all values immutable after order creation)
    subtotal                 NUMERIC(10,2) NOT NULL,
    shipping_fee             NUMERIC(10,2) NOT NULL DEFAULT 0.00,
    discount_amount          NUMERIC(10,2) NOT NULL DEFAULT 0.00,
    total_amount             NUMERIC(10,2) NOT NULL,

    -- Shipping address snapshot (immutable copy from user_addresses)
    shipping_address_id      UUID REFERENCES user_addresses(id) ON DELETE SET NULL,
    recipient_name           VARCHAR(100) NOT NULL,
    recipient_phone          VARCHAR(30)  NOT NULL,
    shipping_street          TEXT         NOT NULL,
    shipping_city            VARCHAR(100) NOT NULL,
    shipping_country         VARCHAR(100) NOT NULL DEFAULT 'Cambodia',

    -- Spatial coordinates
    pickup_location          GEOMETRY(Point, 4326),                -- From warehouse
    destination_location     GEOMETRY(Point, 4326),                -- From user_addresses

    -- Payment & Bakong KHQR
    payment_method           VARCHAR(50)  NOT NULL DEFAULT 'BAKONG_KHQR', -- 'BAKONG_KHQR', 'CASH_ON_DELIVERY'
    payment_currency         VARCHAR(3)   NOT NULL DEFAULT 'USD',         -- 'USD' | 'KHR'
    exchange_rate            NUMERIC(8,2) NOT NULL DEFAULT 4100.00,       -- KHR per USD
    khqr_string              TEXT,                                        -- Raw EMVCo QR code string
    khqr_md5                 VARCHAR(64),                                 -- 32-char hexadecimal hash from Bakong
    khqr_deep_link           TEXT,                                        -- Deep link URL for mobile banking apps
    khqr_expires_at          TIMESTAMPTZ,                                 -- e.g. NOW() + INTERVAL '5 minutes'
    payment_transaction_id   VARCHAR(100),                                -- Bakong external hash or bank reference

    notes                    TEXT,

    -- Timestamps
    dispatched_at            TIMESTAMPTZ,
    delivered_at             TIMESTAMPTZ,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_total_non_negative CHECK (total_amount >= 0)
);

CREATE INDEX idx_orders_customer        ON orders(customer_id);
CREATE INDEX idx_orders_courier         ON orders(courier_id);
CREATE INDEX idx_orders_customer_status ON orders(customer_id, status);
CREATE INDEX idx_orders_courier_status  ON orders(courier_id, status);
CREATE INDEX idx_orders_status          ON orders(status);
CREATE INDEX idx_orders_created_at      ON orders(created_at DESC);
CREATE INDEX idx_orders_dest_geo        ON orders USING GIST(destination_location);
CREATE INDEX idx_orders_pickup_geo      ON orders USING GIST(pickup_location);
CREATE INDEX idx_orders_khqr_md5        ON orders(khqr_md5) WHERE khqr_md5 IS NOT NULL;

-- ============================================================================
-- ORDER ITEMS (Immutable price/attribute snapshots at purchase time)
--
-- INTENTIONAL DENORMALIZATION:
-- Even if a product's price changes tomorrow, or a variant is deleted,
-- the historical record of what the customer paid is permanently preserved.
-- All snapshot_ prefixed columns are frozen at order creation time.
-- ============================================================================
CREATE TABLE order_items (
    id                  UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    order_id            UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    product_id          INT  NOT NULL REFERENCES products(id),
    variant_id          UUID NOT NULL REFERENCES product_variants(id),
    snapshot_title      VARCHAR(255) NOT NULL,
    snapshot_brand      VARCHAR(100) NOT NULL,
    snapshot_color      VARCHAR(50)  NOT NULL,
    snapshot_size       VARCHAR(20)  NOT NULL,
    snapshot_unit_price NUMERIC(10,2) NOT NULL,
    quantity            INT NOT NULL,
    snapshot_image_url  TEXT,

    CONSTRAINT chk_order_item_qty_positive CHECK (quantity > 0)
);

CREATE INDEX idx_order_items_order ON order_items(order_id);

-- ============================================================================
-- ORDER STATUS HISTORY (Audit trail for every state transition)
-- ============================================================================
CREATE TABLE order_status_history (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    order_id    UUID        NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    from_status VARCHAR(30),                                      -- NULL for initial creation
    to_status   VARCHAR(30) NOT NULL,
    changed_by  UUID        REFERENCES users(id),                 -- Admin/System/Courier who triggered
    note        TEXT,
    changed_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_order_status_history_order ON order_status_history(order_id, changed_at DESC);
```

---

### 4.6 Real-Time Delivery Tracking

```sql
-- ============================================================================
-- DELIVERY TRACKING LOGS (GPS checkpoint breadcrumbs)
--
-- High-frequency live updates (every 2-3 seconds) are broadcast over
-- Supabase Realtime WebSockets and NOT written to this table.
-- This table stores CHECKPOINT records every ~30 seconds for:
--   • Historical route playback
--   • ETA recalculation
--   • Dispute resolution
--
-- TELEMETRY FIELD STANDARD (canonical across all clients):
--   • bearing: Direction angle 0.0°-360.0° (0°=North, 90°=East, 180°=South, 270°=West)
--   • speed:   Current speed in km/h
--   • accuracy: Horizontal GPS accuracy in meters (discard if > 30.0m)
-- ============================================================================
CREATE TABLE delivery_tracking_logs (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    order_id    UUID    NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    courier_id  UUID    NOT NULL REFERENCES users(id),
    location    GEOMETRY(Point, 4326) NOT NULL,
    bearing     FLOAT,                                            -- CANONICAL: always "bearing", never "heading"
    speed       FLOAT,                                            -- km/h
    accuracy    FLOAT,                                            -- Horizontal GPS accuracy in meters
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_tracking_logs_order ON delivery_tracking_logs(order_id, recorded_at DESC);
CREATE INDEX idx_tracking_logs_geo   ON delivery_tracking_logs USING GIST(location);
```

---

### 4.7 Content Management (Banners)

```sql
-- ============================================================================
-- HOME BANNERS (Editorial hero slides & promotional cards)
-- Maps to Flutter BannerItem / HeroBannerSlide / CategoryBannerItem models
-- ============================================================================
CREATE TABLE home_banners (
    id            UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    title         VARCHAR(255) NOT NULL,
    subtitle      TEXT,
    image_url     TEXT NOT NULL,
    link_type     VARCHAR(30),                                    -- 'PRODUCT', 'CATEGORY', 'URL', 'DEPARTMENT'
    link_target   VARCHAR(255),                                   -- Product ID, category slug, or external URL
    display_order INT     NOT NULL DEFAULT 0,
    is_active     BOOLEAN NOT NULL DEFAULT TRUE,
    starts_at     TIMESTAMPTZ,
    expires_at    TIMESTAMPTZ
);

CREATE INDEX idx_home_banners_active ON home_banners(is_active, display_order) WHERE is_active = TRUE;
```

---

## 5. Materialized Cache Sync Triggers

```sql
-- ============================================================================
-- TRIGGER: Auto-sync products.rating and products.review_count
-- from product_reviews on INSERT / UPDATE / DELETE
-- ============================================================================
CREATE OR REPLACE FUNCTION fn_sync_product_rating()
RETURNS TRIGGER AS $$
DECLARE
    target_product_id INT;
BEGIN
    IF TG_OP = 'DELETE' THEN
        target_product_id := OLD.product_id;
    ELSE
        target_product_id := NEW.product_id;
    END IF;

    UPDATE products
    SET rating       = COALESCE((SELECT ROUND(AVG(rating)::numeric, 1) FROM product_reviews WHERE product_id = target_product_id), 5.0),
        review_count = (SELECT COUNT(*) FROM product_reviews WHERE product_id = target_product_id),
        updated_at   = NOW()
    WHERE id = target_product_id;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_sync_product_rating
AFTER INSERT OR UPDATE OR DELETE ON product_reviews
FOR EACH ROW EXECUTE FUNCTION fn_sync_product_rating();

-- ============================================================================
-- TRIGGER: Auto-update orders.updated_at on status change
-- ============================================================================
CREATE OR REPLACE FUNCTION fn_orders_updated_at()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = NOW();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_orders_updated_at
BEFORE UPDATE ON orders
FOR EACH ROW EXECUTE FUNCTION fn_orders_updated_at();
```

---

## 6. Seed Data (Departments & Categories)

```sql
-- Seed departments matching Flutter DepartmentTaxonomy
INSERT INTO departments (slug, name, display_order) VALUES
    ('women',       'Women',       1),
    ('men',         'Men',         2),
    ('kids',        'Kids',        3),
    ('accessories', 'Accessories', 4);

-- Example category seeds (extend as needed)
INSERT INTO categories (department_id, slug, name, display_order) VALUES
    ((SELECT id FROM departments WHERE slug = 'women'), 'clothing',  'Clothing',  1),
    ((SELECT id FROM departments WHERE slug = 'women'), 'shoes',     'Shoes',     2),
    ((SELECT id FROM departments WHERE slug = 'women'), 'bags',      'Bags',      3),
    ((SELECT id FROM departments WHERE slug = 'men'),   'clothing',  'Clothing',  1),
    ((SELECT id FROM departments WHERE slug = 'men'),   'shoes',     'Shoes',     2),
    ((SELECT id FROM departments WHERE slug = 'kids'),  'clothing',  'Clothing',  1);

-- Default warehouse
INSERT INTO warehouses (name, address, city, country, location) VALUES
    ('MA Central Atelier', 'Building 42, Norodom Blvd', 'Phnom Penh', 'Cambodia',
     ST_SetSRID(ST_MakePoint(104.9211, 11.5524), 4326));
```

---

## 7. Table Inventory Summary (20 Tables)

| # | Table | Domain | Primary Key | Key Relationships |
| :--- | :--- | :--- | :--- | :--- |
| 1 | `users` | Identity | `UUID (= auth.users.id)` | Supabase Auth bridge |
| 2 | `user_addresses` | Identity | `UUID` | `→ users` |
| 3 | `user_payment_methods` | Identity | `UUID` | `→ users` |
| 4 | `courier_profiles` | Identity | `UUID (= users.id)` | `→ users (1:1)` |
| 5 | `departments` | Taxonomy | `UUID` | Root of hierarchy |
| 6 | `categories` | Taxonomy | `UUID` | `→ departments` |
| 7 | `subcategories` | Taxonomy | `UUID` | `→ categories` |
| 8 | `products` | Catalog | `SERIAL (int)` | `→ subcategories` |
| 9 | `product_images` | Catalog | `UUID` | `→ products` |
| 10 | `product_variants` | Catalog | `UUID` | `→ products` |
| 11 | `product_reviews` | Catalog | `UUID` | `→ products, → users` |
| 12 | `user_cart_items` | Commerce | `UUID` | `→ users, → product_variants` |
| 13 | `user_wishlist` | Commerce | `(user_id, product_id)` | `→ users, → products` |
| 14 | `warehouses` | Fulfillment | `UUID` | Spatial origin |
| 15 | `promotions` | Commerce | `UUID` | Coupon engine |
| 16 | `orders` | Orders | `UUID` | `→ users, → courier_profiles, → promotions, → warehouses` |
| 17 | `order_items` | Orders | `UUID` | `→ orders, → products, → variants` |
| 18 | `order_status_history` | Orders | `UUID` | `→ orders, → users` |
| 19 | `delivery_tracking_logs` | Tracking | `UUID` | `→ orders, → users` |
| 20 | `home_banners` | CMS | `UUID` | Standalone |
