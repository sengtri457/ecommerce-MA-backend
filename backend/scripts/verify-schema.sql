-- Reproducible schema verification assertions for PostgreSQL + PostGIS after Flyway migrations.
DO $$
DECLARE
    expected_ext TEXT;
    expected_table TEXT;
    expected_index TEXT;
    expected_constraint TEXT;
    expected_proc TEXT;
    cat_count INT;
BEGIN
    FOREACH expected_ext IN ARRAY ARRAY['uuid-ossp', 'postgis', 'pg_trgm'] LOOP
        IF NOT EXISTS (SELECT 1 FROM pg_extension WHERE extname = expected_ext) THEN
            RAISE EXCEPTION 'Missing required PostgreSQL extension: %', expected_ext;
        END IF;
    END LOOP;

    FOREACH expected_table IN ARRAY ARRAY[
        'users', 'user_addresses', 'user_payment_methods', 'courier_profiles',
        'departments', 'categories', 'subcategories', 'products', 'product_images',
        'product_variants', 'product_reviews', 'user_cart_items', 'user_wishlist',
        'warehouses', 'promotions', 'orders', 'order_items', 'order_status_history',
        'delivery_tracking_logs', 'home_banners', 'store_settings', 'api_keys',
        'webhook_subscriptions', 'promotion_usages', 'inventory_reservations',
        'payment_transactions', 'payment_status_history', 'refund_requests',
        'user_product_views', 'recommendation_events'
    ] LOOP
        IF NOT EXISTS (
            SELECT 1 FROM pg_class c
            JOIN pg_namespace n ON n.oid = c.relnamespace
            WHERE n.nspname = 'public' AND c.relname = expected_table AND c.relkind = 'r'
        ) THEN
            RAISE EXCEPTION 'Missing canonical table: public.%', expected_table;
        END IF;

        IF NOT EXISTS (
            SELECT 1 FROM pg_class c
            JOIN pg_namespace n ON n.oid = c.relnamespace
            WHERE n.nspname = 'public' AND c.relname = expected_table AND c.relrowsecurity = TRUE
        ) THEN
            RAISE EXCEPTION 'Row Level Security is not enabled on table: public.%', expected_table;
        END IF;
    END LOOP;

    FOREACH expected_index IN ARRAY ARRAY[
        'idx_user_addresses_geo', 'idx_courier_profiles_geo', 'idx_warehouses_geo',
        'idx_orders_dest_geo', 'idx_orders_pickup_geo', 'idx_tracking_logs_geo',
        'uq_user_addresses_single_default', 'uq_user_payment_methods_single_default',
        'idx_orders_pending_khqr_expiry', 'idx_order_items_product', 'idx_order_items_variant',
        'idx_inventory_res_expiry', 'uq_orders_customer_idempotency_key',
        'uq_payment_tx_active_pending_order', 'uq_payment_tx_provider_tx_id',
        'idx_payment_tx_pending_expiry', 'uq_refund_req_active_order',
        'uq_refund_req_customer_idempotency', 'uq_refund_req_payout_ref',
        'idx_orders_status_created_at', 'idx_refund_req_status_completed_at',
        'idx_user_product_views_user_recent', 'idx_rec_events_surface_type_created',
        'idx_rec_events_product_created'
    ] LOOP
        IF NOT EXISTS (
            SELECT 1 FROM pg_indexes WHERE schemaname = 'public' AND indexname = expected_index
        ) THEN
            RAISE EXCEPTION 'Missing expected index: %', expected_index;
        END IF;
    END LOOP;

    FOREACH expected_constraint IN ARRAY ARRAY[
        'uq_categories_department_slug', 'chk_users_role_valid',
        'chk_stock_non_negative', 'chk_variant_price_override_positive',
        'chk_orders_subtotal_non_negative', 'chk_total_non_negative',
        'chk_inventory_res_qty_positive', 'chk_inventory_res_status_valid',
        'uq_inventory_res_key_variant', 'chk_payment_tx_amount_positive',
        'chk_payment_tx_status_valid', 'chk_payment_tx_currency_valid',
        'chk_refund_req_amount_positive', 'chk_refund_req_currency_valid',
        'chk_refund_req_status_valid', 'chk_user_product_views_count_positive',
        'chk_rec_events_surface', 'chk_rec_events_type',
        'chk_rec_events_position_non_negative'
    ] LOOP
        IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = expected_constraint) THEN
            RAISE EXCEPTION 'Missing expected constraint: %', expected_constraint;
        END IF;
    END LOOP;

    FOREACH expected_proc IN ARRAY ARRAY[
        'fn_sync_product_rating', 'fn_orders_updated_at'
    ] LOOP
        IF NOT EXISTS (SELECT 1 FROM pg_proc WHERE proname = expected_proc) THEN
            RAISE EXCEPTION 'Missing expected database function: %', expected_proc;
        END IF;
    END LOOP;

    SELECT COUNT(*) INTO cat_count FROM categories;
    IF cat_count < 6 THEN
        RAISE EXCEPTION 'Expected at least 6 seeded categories across departments, found %', cat_count;
    END IF;
END $$;
