-- ============================================================================
-- MA E-Commerce: PostgREST Security & Row Level Security Guardrails (V1.2)
-- Purpose: Hardens the PostgreSQL database against direct PostgREST table mutations
--          by revoking mutation privileges from anon and authenticated roles
--          and enabling Row Level Security across all 24 public schema tables.
-- Apply after: V1_1__database_audit_fixes.sql
-- ============================================================================

-- 1. REVOKE DIRECT MUTATION ACCESS FROM PUBLIC SUPABASE ROLES
-- In Supabase, PostgREST automatically exposes schema public to roles 'anon' and 'authenticated'.
-- Revoking INSERT, UPDATE, DELETE, and TRUNCATE enforces that all business data mutations
-- must route through Spring Boot's transactional engine.
DO $$
BEGIN
    -- Check and revoke privileges from 'anon' if the role exists (Supabase environment)
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON ALL TABLES IN SCHEMA public FROM anon;
        REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM anon;
        ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLES FROM anon;
        ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON SEQUENCES FROM anon;
    END IF;

    -- Check and revoke privileges from 'authenticated' if the role exists (Supabase environment)
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON ALL TABLES IN SCHEMA public FROM authenticated;
        REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM authenticated;
        ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLES FROM authenticated;
        ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON SEQUENCES FROM authenticated;
    END IF;
END $$;

-- 2. ENABLE ROW LEVEL SECURITY (RLS) ON ALL 24 CANONICAL PUBLIC TABLES
-- RLS is enabled by default with zero public policies. This guarantees that direct PostgREST
-- requests receive zero rows / 403 Forbidden.
-- Spring Boot connects as the database/table owner (ma_admin / postgres), which possesses
-- the BYPASSRLS attribute, guaranteeing 100% full access with ZERO query performance overhead.

-- Core User & Profile Domain
ALTER TABLE users ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_addresses ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_payment_methods ENABLE ROW LEVEL SECURITY;
ALTER TABLE courier_profiles ENABLE ROW LEVEL SECURITY;

-- Catalog Hierarchy Domain
ALTER TABLE departments ENABLE ROW LEVEL SECURITY;
ALTER TABLE categories ENABLE ROW LEVEL SECURITY;
ALTER TABLE subcategories ENABLE ROW LEVEL SECURITY;
ALTER TABLE products ENABLE ROW LEVEL SECURITY;
ALTER TABLE product_images ENABLE ROW LEVEL SECURITY;
ALTER TABLE product_variants ENABLE ROW LEVEL SECURITY;
ALTER TABLE product_reviews ENABLE ROW LEVEL SECURITY;

-- Cart, Wishlist & Fulfillment Domain
ALTER TABLE user_cart_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_wishlist ENABLE ROW LEVEL SECURITY;
ALTER TABLE warehouses ENABLE ROW LEVEL SECURITY;
ALTER TABLE promotions ENABLE ROW LEVEL SECURITY;

-- Orders, Logistics & Tracking Domain
ALTER TABLE orders ENABLE ROW LEVEL SECURITY;
ALTER TABLE order_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE order_status_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE delivery_tracking_logs ENABLE ROW LEVEL SECURITY;
ALTER TABLE home_banners ENABLE ROW LEVEL SECURITY;

-- Audit & Portal Settings Domain (from V1.1)
ALTER TABLE store_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE api_keys ENABLE ROW LEVEL SECURITY;
ALTER TABLE webhook_subscriptions ENABLE ROW LEVEL SECURITY;
ALTER TABLE promotion_usages ENABLE ROW LEVEL SECURITY;
