-- Additive schema constraints, category uniqueness alignment, and operational indexes.

-- 1. Scope category slug uniqueness to department_id instead of global uniqueness
ALTER TABLE categories DROP CONSTRAINT IF EXISTS categories_slug_key;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'uq_categories_department_slug'
    ) THEN
        ALTER TABLE categories
            ADD CONSTRAINT uq_categories_department_slug UNIQUE (department_id, slug);
    END IF;
END $$;

-- Re-seed categories that V1 skipped due to the previous global slug uniqueness constraint
INSERT INTO categories (department_id, slug, name, display_order) VALUES
    ((SELECT id FROM departments WHERE slug = 'men'),   'clothing', 'Clothing', 1),
    ((SELECT id FROM departments WHERE slug = 'men'),   'shoes',    'Shoes',    2),
    ((SELECT id FROM departments WHERE slug = 'kids'),  'clothing', 'Clothing', 1)
ON CONFLICT (department_id, slug) DO NOTHING;

-- 2. Single default address and payment method per user
CREATE UNIQUE INDEX IF NOT EXISTS uq_user_addresses_single_default
    ON user_addresses(user_id) WHERE is_default = TRUE;

CREATE UNIQUE INDEX IF NOT EXISTS uq_user_payment_methods_single_default
    ON user_payment_methods(user_id) WHERE is_default = TRUE;

-- 3. Business-invariant CHECK constraints
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_users_role_valid') THEN
        ALTER TABLE users
            ADD CONSTRAINT chk_users_role_valid
            CHECK (role IN ('ROLE_ADMIN', 'ROLE_STAFF', 'ROLE_COURIER', 'ROLE_CUSTOMER'));
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_variant_price_override_positive') THEN
        ALTER TABLE product_variants
            ADD CONSTRAINT chk_variant_price_override_positive
            CHECK (price_override IS NULL OR price_override > 0);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_courier_rating_range') THEN
        ALTER TABLE courier_profiles
            ADD CONSTRAINT chk_courier_rating_range
            CHECK (rating >= 0.0 AND rating <= 5.0);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_courier_deliveries_non_negative') THEN
        ALTER TABLE courier_profiles
            ADD CONSTRAINT chk_courier_deliveries_non_negative
            CHECK (total_deliveries >= 0);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_promo_min_order_non_negative') THEN
        ALTER TABLE promotions
            ADD CONSTRAINT chk_promo_min_order_non_negative
            CHECK (min_order_amount >= 0);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_promo_times_used_non_negative') THEN
        ALTER TABLE promotions
            ADD CONSTRAINT chk_promo_times_used_non_negative
            CHECK (times_used >= 0);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_promo_max_usage_positive') THEN
        ALTER TABLE promotions
            ADD CONSTRAINT chk_promo_max_usage_positive
            CHECK (max_usage IS NULL OR max_usage > 0);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_promo_max_usage_per_user_positive') THEN
        ALTER TABLE promotions
            ADD CONSTRAINT chk_promo_max_usage_per_user_positive
            CHECK (max_usage_per_user > 0);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_promo_max_discount_positive') THEN
        ALTER TABLE promotions
            ADD CONSTRAINT chk_promo_max_discount_positive
            CHECK (max_discount_amount IS NULL OR max_discount_amount > 0);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_promo_window_valid') THEN
        ALTER TABLE promotions
            ADD CONSTRAINT chk_promo_window_valid
            CHECK (starts_at IS NULL OR expires_at IS NULL OR expires_at > starts_at);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_orders_subtotal_non_negative') THEN
        ALTER TABLE orders
            ADD CONSTRAINT chk_orders_subtotal_non_negative
            CHECK (subtotal >= 0);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_orders_shipping_fee_non_negative') THEN
        ALTER TABLE orders
            ADD CONSTRAINT chk_orders_shipping_fee_non_negative
            CHECK (shipping_fee >= 0);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_orders_discount_non_negative') THEN
        ALTER TABLE orders
            ADD CONSTRAINT chk_orders_discount_non_negative
            CHECK (discount_amount >= 0);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_orders_exchange_rate_positive') THEN
        ALTER TABLE orders
            ADD CONSTRAINT chk_orders_exchange_rate_positive
            CHECK (exchange_rate > 0);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_order_item_unit_price_non_negative') THEN
        ALTER TABLE order_items
            ADD CONSTRAINT chk_order_item_unit_price_non_negative
            CHECK (snapshot_unit_price >= 0);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_store_exchange_rate_positive') THEN
        ALTER TABLE store_settings
            ADD CONSTRAINT chk_store_exchange_rate_positive
            CHECK (exchange_rate_khr > 0);
    END IF;
END $$;

-- 4. Missing foreign-key and operational query indexes
CREATE INDEX IF NOT EXISTS idx_product_variants_active
    ON product_variants(product_id) WHERE is_active = TRUE AND deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_orders_pending_khqr_expiry
    ON orders(khqr_expires_at) WHERE status = 'PAYMENT_PENDING' AND khqr_expires_at IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_orders_promotion
    ON orders(promotion_id) WHERE promotion_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_orders_warehouse
    ON orders(warehouse_id) WHERE warehouse_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_order_items_product
    ON order_items(product_id);

CREATE INDEX IF NOT EXISTS idx_order_items_variant
    ON order_items(variant_id);

CREATE INDEX IF NOT EXISTS idx_cart_items_variant
    ON user_cart_items(variant_id);

CREATE INDEX IF NOT EXISTS idx_api_keys_created_by
    ON api_keys(created_by);
