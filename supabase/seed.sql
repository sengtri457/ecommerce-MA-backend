-- ===================================================================
-- Supabase Local Seed Data: Personas & Deterministic Test Accounts
-- Target: auth.users (GoTrue) & public.users (Bridge Pattern)
-- Note: Deterministic UUIDs allow Spring Boot and Flutter tests to link
-- ===================================================================

-- Standard Bcrypt Hash for "password123" ($2a$10$abcdefgh...)
-- $2a$10$wT0H7c5kGZ5VeqbT9hE5aO2uGj6h7mUjP1q7A6L/Qx7H3qfD9M0kG

DO $$
DECLARE
    v_admin_id UUID := 'a0000000-0000-0000-0000-000000000001';
    v_courier_id UUID := 'c0000000-0000-0000-0000-000000000002';
    v_customer_id UUID := 'd0000000-0000-0000-0000-000000000003';
    v_hash TEXT := '$2a$10$6rXp2V6h/G3nF/tO8zG9ve5p1B.k9hC7L.4s1v4fD4qF4aE0uG.0u';
BEGIN
    -- 1. Seed Supabase Auth Schema (if GoTrue auth schema exists)
    IF EXISTS (
        SELECT 1 FROM information_schema.tables 
        WHERE table_schema = 'auth' AND table_name = 'users'
    ) THEN
        -- Admin User
        INSERT INTO auth.users (
            id, instance_id, aud, role, email, encrypted_password, email_confirmed_at,
            raw_app_meta_data, raw_user_meta_data, is_super_admin, created_at, updated_at
        ) VALUES (
            v_admin_id,
            '00000000-0000-0000-0000-000000000000',
            'authenticated',
            'authenticated',
            'admin@ma-luxury.com',
            v_hash,
            NOW(),
            '{"provider":"email","providers":["email"],"roles":["ADMIN"]}'::jsonb,
            '{"full_name":"MA Operations Director","phone_number":"+85512000001"}'::jsonb,
            false,
            NOW(),
            NOW()
        ) ON CONFLICT (id) DO UPDATE SET
            raw_app_meta_data = EXCLUDED.raw_app_meta_data,
            raw_user_meta_data = EXCLUDED.raw_user_meta_data;

        -- Courier User
        INSERT INTO auth.users (
            id, instance_id, aud, role, email, encrypted_password, email_confirmed_at,
            raw_app_meta_data, raw_user_meta_data, is_super_admin, created_at, updated_at
        ) VALUES (
            v_courier_id,
            '00000000-0000-0000-0000-000000000000',
            'authenticated',
            'authenticated',
            'courier@ma-luxury.com',
            v_hash,
            NOW(),
            '{"provider":"email","providers":["email"],"roles":["COURIER"]}'::jsonb,
            '{"full_name":"Sophea Express Courier","phone_number":"+85512000002"}'::jsonb,
            false,
            NOW(),
            NOW()
        ) ON CONFLICT (id) DO UPDATE SET
            raw_app_meta_data = EXCLUDED.raw_app_meta_data,
            raw_user_meta_data = EXCLUDED.raw_user_meta_data;

        -- Customer User
        INSERT INTO auth.users (
            id, instance_id, aud, role, email, encrypted_password, email_confirmed_at,
            raw_app_meta_data, raw_user_meta_data, is_super_admin, created_at, updated_at
        ) VALUES (
            v_customer_id,
            '00000000-0000-0000-0000-000000000000',
            'authenticated',
            'authenticated',
            'customer@ma-luxury.com',
            v_hash,
            NOW(),
            '{"provider":"email","providers":["email"],"roles":["CUSTOMER"]}'::jsonb,
            '{"full_name":"Dara Chamnan","phone_number":"+85512000003"}'::jsonb,
            false,
            NOW(),
            NOW()
        ) ON CONFLICT (id) DO UPDATE SET
            raw_app_meta_data = EXCLUDED.raw_app_meta_data,
            raw_user_meta_data = EXCLUDED.raw_user_meta_data;
    END IF;

    -- 2. Seed Public Users Bridge Table (if Flyway public.users table exists)
    IF EXISTS (
        SELECT 1 FROM information_schema.tables 
        WHERE table_schema = 'public' AND table_name = 'users'
    ) THEN
        INSERT INTO public.users (
            id, email, full_name, phone_number, tier, role, is_active, created_at, updated_at
        ) VALUES 
        (
            v_admin_id,
            'admin@ma-luxury.com',
            'MA Operations Director',
            '+85512000001',
            'VIP',
            'ROLE_ADMIN',
            true,
            NOW(),
            NOW()
        ),
        (
            v_courier_id,
            'courier@ma-luxury.com',
            'Sophea Express Courier',
            '+85512000002',
            'Member',
            'ROLE_COURIER',
            true,
            NOW(),
            NOW()
        ),
        (
            v_customer_id,
            'customer@ma-luxury.com',
            'Dara Chamnan',
            '+85512000003',
            'Gold',
            'ROLE_CUSTOMER',
            true,
            NOW(),
            NOW()
        )
        ON CONFLICT (id) DO UPDATE SET
            email = EXCLUDED.email,
            full_name = EXCLUDED.full_name,
            role = EXCLUDED.role,
            tier = EXCLUDED.tier;
    END IF;

    -- 3. Seed Courier Profile Extension (if public.courier_profiles exists)
    IF EXISTS (
        SELECT 1 FROM information_schema.tables 
        WHERE table_schema = 'public' AND table_name = 'courier_profiles'
    ) THEN
        INSERT INTO public.courier_profiles (
            user_id, vehicle_type, license_plate, is_active, current_location
        ) VALUES (
            v_courier_id,
            'Motorcycle',
            '1AB-9988',
            true,
            ST_SetSRID(ST_MakePoint(104.9282, 11.5564), 4326) -- Phnom Penh center
        )
        ON CONFLICT (user_id) DO UPDATE SET
            vehicle_type = EXCLUDED.vehicle_type,
            is_active = EXCLUDED.is_active;
    END IF;

END $$;
