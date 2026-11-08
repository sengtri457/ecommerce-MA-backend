-- ============================================================================
-- MA E-Commerce: Canonical Database Schema (V1.0)
-- Engine: PostgreSQL 16+ with PostGIS 3.4, pg_trgm, uuid-ossp
-- ============================================================================

-- 1. Extensions
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "postgis";
CREATE EXTENSION IF NOT EXISTS "pg_trgm";

-- 2. Types & Enums
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_type WHERE typname = 'order_status_enum') THEN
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
    END IF;
END$$;

-- 3. Identity & Users
CREATE TABLE IF NOT EXISTS users (
    id              UUID PRIMARY KEY,                             -- Mirrors Supabase auth.users.id
    email           VARCHAR(255) UNIQUE NOT NULL,
    full_name       VARCHAR(120),
    phone_number    VARCHAR(30),
    avatar_url      TEXT,
    tier            VARCHAR(30)  NOT NULL DEFAULT 'Member',
    role            VARCHAR(30)  NOT NULL DEFAULT 'ROLE_CUSTOMER',
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS user_addresses (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id         UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    label           VARCHAR(50)  NOT NULL DEFAULT 'Home',
    recipient_name  VARCHAR(100),
    phone           VARCHAR(30),
    street          TEXT         NOT NULL,
    city            VARCHAR(100) NOT NULL,
    country         VARCHAR(100) NOT NULL DEFAULT 'Cambodia',
    postal_code     VARCHAR(20),
    location        GEOMETRY(Point, 4326),
    is_default      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_user_addresses_user ON user_addresses(user_id);
CREATE INDEX IF NOT EXISTS idx_user_addresses_geo  ON user_addresses USING GIST(location);

CREATE TABLE IF NOT EXISTS user_payment_methods (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id         UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    brand           VARCHAR(30)  NOT NULL,
    last4           VARCHAR(4)   NOT NULL,
    expiry          VARCHAR(7)   NOT NULL,
    is_default      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_user_payment_methods_user ON user_payment_methods(user_id);

CREATE TABLE IF NOT EXISTS courier_profiles (
    user_id          UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    vehicle_type     VARCHAR(30)  NOT NULL DEFAULT 'Motorcycle',
    plate_number     VARCHAR(20),
    is_online        BOOLEAN      NOT NULL DEFAULT FALSE,
    current_location GEOMETRY(Point, 4326),
    rating           NUMERIC(2,1) NOT NULL DEFAULT 5.0,
    total_deliveries INT          NOT NULL DEFAULT 0,
    last_seen_at     TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_courier_profiles_geo    ON courier_profiles USING GIST(current_location);
CREATE INDEX IF NOT EXISTS idx_courier_profiles_online ON courier_profiles(is_online) WHERE is_online = TRUE;

-- 4. Catalog & Taxonomy
CREATE TABLE IF NOT EXISTS departments (
    id            UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    slug          VARCHAR(50) UNIQUE NOT NULL,
    name          VARCHAR(100) NOT NULL,
    icon_url      TEXT,
    display_order INT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS categories (
    id             UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    department_id  UUID         NOT NULL REFERENCES departments(id) ON DELETE CASCADE,
    slug           VARCHAR(100) UNIQUE NOT NULL,
    name           VARCHAR(100) NOT NULL,
    image_url      TEXT,
    icon_url       TEXT,
    display_order  INT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_categories_dept ON categories(department_id);

CREATE TABLE IF NOT EXISTS subcategories (
    id            UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    category_id   UUID         NOT NULL REFERENCES categories(id) ON DELETE CASCADE,
    slug          VARCHAR(100) NOT NULL,
    name          VARCHAR(100) NOT NULL,
    icon_url      TEXT,
    UNIQUE(category_id, slug)
);

CREATE INDEX IF NOT EXISTS idx_subcategories_cat ON subcategories(category_id);

CREATE TABLE IF NOT EXISTS products (
    id               SERIAL PRIMARY KEY,
    uuid_id          UUID         UNIQUE NOT NULL DEFAULT uuid_generate_v4(),
    subcategory_id   UUID         NOT NULL REFERENCES subcategories(id) ON DELETE RESTRICT,
    title            VARCHAR(255) NOT NULL,
    brand            VARCHAR(100) NOT NULL,
    description      TEXT,
    material         TEXT,
    care             TEXT,
    base_price       NUMERIC(10,2) NOT NULL,
    original_price   NUMERIC(10,2) NOT NULL,
    discount_percent INT          NOT NULL DEFAULT 0,
    rating           NUMERIC(2,1) NOT NULL DEFAULT 5.0,
    review_count     INT          NOT NULL DEFAULT 0,
    is_new           BOOLEAN      NOT NULL DEFAULT FALSE,
    is_featured      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_base_price_positive     CHECK (base_price > 0),
    CONSTRAINT chk_original_price_positive CHECK (original_price > 0),
    CONSTRAINT chk_discount_percent_range  CHECK (discount_percent >= 0 AND discount_percent <= 100),
    CONSTRAINT chk_rating_range            CHECK (rating >= 0.0 AND rating <= 5.0)
);

CREATE INDEX IF NOT EXISTS idx_products_subcategory ON products(subcategory_id);
CREATE INDEX IF NOT EXISTS idx_products_brand       ON products(brand);
CREATE INDEX IF NOT EXISTS idx_products_featured    ON products(is_featured) WHERE is_featured = TRUE;
CREATE INDEX IF NOT EXISTS idx_products_title_trgm  ON products USING GIN(title gin_trgm_ops);
CREATE INDEX IF NOT EXISTS idx_products_brand_trgm  ON products USING GIN(brand gin_trgm_ops);

CREATE TABLE IF NOT EXISTS product_images (
    id            UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    product_id    INT  NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    image_url     TEXT NOT NULL,
    display_order INT  NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_product_images_product ON product_images(product_id);

CREATE TABLE IF NOT EXISTS product_variants (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    product_id      INT          NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    sku             VARCHAR(64)  UNIQUE NOT NULL,
    color_name      VARCHAR(50)  NOT NULL,
    color_hex       VARCHAR(7)   NOT NULL,
    size            VARCHAR(20)  NOT NULL,
    stock_quantity  INT          NOT NULL DEFAULT 0,
    price_override  NUMERIC(10,2),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_stock_non_negative CHECK (stock_quantity >= 0),
    UNIQUE(product_id, color_name, size)
);

CREATE INDEX IF NOT EXISTS idx_variants_product ON product_variants(product_id);
CREATE INDEX IF NOT EXISTS idx_variants_sku     ON product_variants(sku);

CREATE TABLE IF NOT EXISTS product_reviews (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    product_id  INT          NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    user_id     UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    rating      NUMERIC(2,1) NOT NULL,
    title       VARCHAR(255),
    comment     TEXT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_review_rating_range CHECK (rating >= 1.0 AND rating <= 5.0),
    UNIQUE(product_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_product_reviews_product ON product_reviews(product_id);
CREATE INDEX IF NOT EXISTS idx_product_reviews_user    ON product_reviews(user_id);

-- 5. Commerce: Cart & Wishlist
CREATE TABLE IF NOT EXISTS user_cart_items (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id     UUID    NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    variant_id  UUID    NOT NULL REFERENCES product_variants(id) ON DELETE CASCADE,
    quantity    INT     NOT NULL DEFAULT 1,
    is_selected BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_cart_quantity_positive CHECK (quantity > 0),
    UNIQUE(user_id, variant_id)
);

CREATE INDEX IF NOT EXISTS idx_cart_items_user ON user_cart_items(user_id);

CREATE TABLE IF NOT EXISTS user_wishlist (
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    product_id  INT  NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    PRIMARY KEY(user_id, product_id)
);

-- 6. Fulfillment, Warehouses & Promotions
CREATE TABLE IF NOT EXISTS warehouses (
    id        UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name      VARCHAR(100) NOT NULL,
    address   TEXT         NOT NULL,
    city      VARCHAR(100) NOT NULL,
    country   VARCHAR(100) NOT NULL DEFAULT 'Cambodia',
    location  GEOMETRY(Point, 4326) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE INDEX IF NOT EXISTS idx_warehouses_geo ON warehouses USING GIST(location);

CREATE TABLE IF NOT EXISTS promotions (
    id               UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    code             VARCHAR(50) UNIQUE NOT NULL,
    discount_type    VARCHAR(20) NOT NULL,
    discount_value   NUMERIC(10,2) NOT NULL,
    min_order_amount NUMERIC(10,2) NOT NULL DEFAULT 0.00,
    max_usage        INT,
    times_used       INT NOT NULL DEFAULT 0,
    starts_at        TIMESTAMPTZ,
    expires_at       TIMESTAMPTZ,
    is_active        BOOLEAN NOT NULL DEFAULT TRUE,

    CONSTRAINT chk_discount_value_positive CHECK (discount_value > 0),
    CONSTRAINT chk_discount_type_valid     CHECK (discount_type IN ('PERCENTAGE', 'FIXED_AMOUNT'))
);

-- 7. Orders & Payments
CREATE TABLE IF NOT EXISTS orders (
    id                       UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    order_number             VARCHAR(32) UNIQUE NOT NULL,
    customer_id              UUID NOT NULL REFERENCES users(id),
    courier_id               UUID REFERENCES users(id),
    promotion_id             UUID REFERENCES promotions(id),
    warehouse_id             UUID REFERENCES warehouses(id),

    status                   order_status_enum NOT NULL DEFAULT 'PAYMENT_PENDING',

    subtotal                 NUMERIC(10,2) NOT NULL,
    shipping_fee             NUMERIC(10,2) NOT NULL DEFAULT 0.00,
    discount_amount          NUMERIC(10,2) NOT NULL DEFAULT 0.00,
    total_amount             NUMERIC(10,2) NOT NULL,

    shipping_address_id      UUID REFERENCES user_addresses(id) ON DELETE SET NULL,
    recipient_name           VARCHAR(100) NOT NULL,
    recipient_phone          VARCHAR(30)  NOT NULL,
    shipping_street          TEXT         NOT NULL,
    shipping_city            VARCHAR(100) NOT NULL,
    shipping_country         VARCHAR(100) NOT NULL DEFAULT 'Cambodia',

    pickup_location          GEOMETRY(Point, 4326),
    destination_location     GEOMETRY(Point, 4326),

    payment_method           VARCHAR(50)  NOT NULL DEFAULT 'BAKONG_KHQR',
    payment_currency         VARCHAR(3)   NOT NULL DEFAULT 'USD',
    exchange_rate            NUMERIC(8,2) NOT NULL DEFAULT 4100.00,
    khqr_string              TEXT,
    khqr_md5                 VARCHAR(64),
    khqr_deep_link           TEXT,
    khqr_expires_at          TIMESTAMPTZ,
    payment_transaction_id   VARCHAR(100),

    notes                    TEXT,

    dispatched_at            TIMESTAMPTZ,
    delivered_at             TIMESTAMPTZ,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_total_non_negative CHECK (total_amount >= 0)
);

CREATE INDEX IF NOT EXISTS idx_orders_customer        ON orders(customer_id);
CREATE INDEX IF NOT EXISTS idx_orders_courier         ON orders(courier_id);
CREATE INDEX IF NOT EXISTS idx_orders_customer_status ON orders(customer_id, status);
CREATE INDEX IF NOT EXISTS idx_orders_courier_status  ON orders(courier_id, status);
CREATE INDEX IF NOT EXISTS idx_orders_status          ON orders(status);
CREATE INDEX IF NOT EXISTS idx_orders_created_at      ON orders(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_orders_dest_geo        ON orders USING GIST(destination_location);
CREATE INDEX IF NOT EXISTS idx_orders_pickup_geo      ON orders USING GIST(pickup_location);
CREATE INDEX IF NOT EXISTS idx_orders_khqr_md5        ON orders(khqr_md5) WHERE khqr_md5 IS NOT NULL;

CREATE TABLE IF NOT EXISTS order_items (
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

CREATE INDEX IF NOT EXISTS idx_order_items_order ON order_items(order_id);

CREATE TABLE IF NOT EXISTS order_status_history (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    order_id    UUID        NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    from_status VARCHAR(30),
    to_status   VARCHAR(30) NOT NULL,
    changed_by  UUID        REFERENCES users(id),
    note        TEXT,
    changed_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_order_status_history_order ON order_status_history(order_id, changed_at DESC);

-- 8. Tracking Logs & Banners
CREATE TABLE IF NOT EXISTS delivery_tracking_logs (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    order_id    UUID    NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    courier_id  UUID    NOT NULL REFERENCES users(id),
    location    GEOMETRY(Point, 4326) NOT NULL,
    bearing     FLOAT,
    speed       FLOAT,
    accuracy    FLOAT,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_tracking_logs_order ON delivery_tracking_logs(order_id, recorded_at DESC);
CREATE INDEX IF NOT EXISTS idx_tracking_logs_geo   ON delivery_tracking_logs USING GIST(location);

CREATE TABLE IF NOT EXISTS home_banners (
    id            UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    title         VARCHAR(255) NOT NULL,
    subtitle      TEXT,
    image_url     TEXT NOT NULL,
    link_type     VARCHAR(30),
    link_target   VARCHAR(255),
    display_order INT     NOT NULL DEFAULT 0,
    is_active     BOOLEAN NOT NULL DEFAULT TRUE,
    starts_at     TIMESTAMPTZ,
    expires_at    TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_home_banners_active ON home_banners(is_active, display_order) WHERE is_active = TRUE;

-- 9. Materialized Cache Sync Triggers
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

DROP TRIGGER IF EXISTS trg_sync_product_rating ON product_reviews;
CREATE TRIGGER trg_sync_product_rating
AFTER INSERT OR UPDATE OR DELETE ON product_reviews
FOR EACH ROW EXECUTE FUNCTION fn_sync_product_rating();

CREATE OR REPLACE FUNCTION fn_orders_updated_at()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = NOW();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_orders_updated_at ON orders;
CREATE TRIGGER trg_orders_updated_at
BEFORE UPDATE ON orders
FOR EACH ROW EXECUTE FUNCTION fn_orders_updated_at();

-- 10. Initial Seed Data
INSERT INTO departments (slug, name, display_order) VALUES
    ('women',       'Women',       1),
    ('men',         'Men',         2),
    ('kids',        'Kids',        3),
    ('accessories', 'Accessories', 4)
ON CONFLICT (slug) DO NOTHING;

INSERT INTO categories (department_id, slug, name, display_order) VALUES
    ((SELECT id FROM departments WHERE slug = 'women'), 'clothing',  'Clothing',  1),
    ((SELECT id FROM departments WHERE slug = 'women'), 'shoes',     'Shoes',     2),
    ((SELECT id FROM departments WHERE slug = 'women'), 'bags',      'Bags',      3),
    ((SELECT id FROM departments WHERE slug = 'men'),   'clothing',  'Clothing',  1),
    ((SELECT id FROM departments WHERE slug = 'men'),   'shoes',     'Shoes',     2),
    ((SELECT id FROM departments WHERE slug = 'kids'),  'clothing',  'Clothing',  1)
ON CONFLICT (slug) DO NOTHING;

INSERT INTO warehouses (name, address, city, country, location) VALUES
    ('MA Central Atelier', 'Building 42, Norodom Blvd', 'Phnom Penh', 'Cambodia',
     ST_SetSRID(ST_MakePoint(104.9211, 11.5524), 4326))
ON CONFLICT DO NOTHING;
