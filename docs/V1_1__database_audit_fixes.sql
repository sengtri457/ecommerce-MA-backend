-- ============================================================================
-- MA E-Commerce: Database Audit Fixes & Schema Enhancements (V1.1)
-- Purpose: Resolves 5 critical gaps identified during the Senior DB Architecture Audit.
-- Apply after: DATABASE_CANONICAL_SCHEMA.md (V1.0)
-- ============================================================================

-- 1. CATALOG SOFT-DELETE & VISIBILITY CONTROLS
ALTER TABLE products 
    ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ;

ALTER TABLE product_variants 
    ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_products_active 
    ON products(subcategory_id) 
    WHERE is_active = TRUE AND deleted_at IS NULL;

-- 2. ADMIN PORTAL SETTINGS TABLES
CREATE TABLE IF NOT EXISTS store_settings (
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

-- Seed single store settings row if empty
INSERT INTO store_settings (store_name) 
SELECT 'MA Atelier' 
WHERE NOT EXISTS (SELECT 1 FROM store_settings);

CREATE TABLE IF NOT EXISTS api_keys (
    id             UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name           VARCHAR(100) NOT NULL,
    prefix         VARCHAR(12)  NOT NULL,                        -- e.g. 'ma_live_a1b2'
    secret_hash    VARCHAR(255) NOT NULL,                        -- BCrypt / Argon2 hash
    scopes         VARCHAR(50)[] NOT NULL DEFAULT '{"READ_ORDERS"}',
    created_by     UUID         NOT NULL REFERENCES users(id),
    expires_at     TIMESTAMPTZ,
    last_used_at   TIMESTAMPTZ,
    revoked_at     TIMESTAMPTZ,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_api_keys_lookup 
    ON api_keys(prefix) 
    WHERE revoked_at IS NULL;

CREATE TABLE IF NOT EXISTS webhook_subscriptions (
    id                 UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    target_url         TEXT         NOT NULL,
    description        VARCHAR(255),
    secret_key         VARCHAR(64)  NOT NULL,
    subscribed_events  VARCHAR(50)[] NOT NULL,
    is_active          BOOLEAN      NOT NULL DEFAULT TRUE,
    failure_count      INT          NOT NULL DEFAULT 0,
    last_dispatched_at TIMESTAMPTZ,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- 3. PROMOTIONS FRAUD & MAXIMUM CAP SAFEGUARDS
ALTER TABLE promotions
    ADD COLUMN IF NOT EXISTS max_discount_amount NUMERIC(10,2),
    ADD COLUMN IF NOT EXISTS max_usage_per_user  INT NOT NULL DEFAULT 1;

CREATE TABLE IF NOT EXISTS promotion_usages (
    id           UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    promotion_id UUID NOT NULL REFERENCES promotions(id) ON DELETE CASCADE,
    user_id      UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    order_id     UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    used_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(promotion_id, user_id, order_id)
);

CREATE INDEX IF NOT EXISTS idx_promo_usages_user 
    ON promotion_usages(promotion_id, user_id);

-- 4. BAKONG KHQR STOCK UNLOCKING FUNCTION FOR EXPIRED ORDERS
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
        -- Restock all variants
        FOR item IN SELECT variant_id, quantity FROM order_items WHERE order_id = expired_order.id LOOP
            UPDATE product_variants 
            SET stock_quantity = stock_quantity + item.quantity 
            WHERE id = item.variant_id;
        END LOOP;

        -- Transition order status to CANCELLED
        UPDATE orders 
        SET status = 'CANCELLED', updated_at = NOW() 
        WHERE id = expired_order.id;

        -- Record in audit trail
        INSERT INTO order_status_history (order_id, from_status, to_status, note)
        VALUES (expired_order.id, 'PAYMENT_PENDING', 'CANCELLED', 'Auto-cancelled: Bakong KHQR expired (15m timeout)');

        released_count := released_count + 1;
    END LOOP;

    RETURN released_count;
END;
$$ LANGUAGE plpgsql;

-- 5. TRIGGER FIX: PRODUCT RATING DEFAULT FOR NEW/DELETED REVIEWS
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
    SET rating       = COALESCE((SELECT ROUND(AVG(rating)::numeric, 1) FROM product_reviews WHERE product_id = target_product_id), 0.0),
        review_count = (SELECT COUNT(*) FROM product_reviews WHERE product_id = target_product_id),
        updated_at   = NOW()
    WHERE id = target_product_id;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql;
