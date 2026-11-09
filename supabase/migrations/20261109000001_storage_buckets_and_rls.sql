-- ===================================================================
-- Supabase Storage Configuration & Row Level Security Policies
-- Migration: 20261109000001_storage_buckets_and_rls.sql
-- Subsystem: Storage & CDN Distribution (Dual-Power Architecture)
-- Target Schemas: storage
-- Note: Does NOT modify schema 'public' (managed exclusively by Flyway)
-- ===================================================================

-- 1. Idempotent Storage Buckets Provisioning
INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES 
  (
    'catalog-media', 
    'catalog-media', 
    true, 
    15728640, -- 15MB limit
    ARRAY['image/jpeg', 'image/png', 'image/webp']
  ),
  (
    'delivery-proofs', 
    'delivery-proofs', 
    false, 
    15728640, -- 15MB limit
    ARRAY['image/jpeg', 'image/png', 'image/webp']
  )
ON CONFLICT (id) DO UPDATE SET 
  public = EXCLUDED.public,
  file_size_limit = EXCLUDED.file_size_limit,
  allowed_mime_types = EXCLUDED.allowed_mime_types;

-- 2. Clean Existing Policies (Ensures Idempotent Execution)
DROP POLICY IF EXISTS "Public catalog view" ON storage.objects;
DROP POLICY IF EXISTS "Admin catalog media insert" ON storage.objects;
DROP POLICY IF EXISTS "Admin catalog media update" ON storage.objects;
DROP POLICY IF EXISTS "Admin catalog media delete" ON storage.objects;
DROP POLICY IF EXISTS "Courier and admin upload delivery proofs" ON storage.objects;
DROP POLICY IF EXISTS "Authorized users view delivery proofs" ON storage.objects;

-- 3. Bucket: 'catalog-media' (Public Read, Admin Write)
-- Any client (anon or authenticated) can download and view product media over CDN
CREATE POLICY "Public catalog view"
ON storage.objects FOR SELECT
USING (bucket_id = 'catalog-media');

-- Only users with server-managed ADMIN role in app_metadata can upload catalog images
CREATE POLICY "Admin catalog media insert"
ON storage.objects FOR INSERT
TO authenticated
WITH CHECK (
  bucket_id = 'catalog-media' AND (
    ((auth.jwt() -> 'app_metadata' -> 'roles') ? 'ADMIN') OR
    ((auth.jwt() -> 'app_metadata' ->> 'role') = 'ADMIN')
  )
);

CREATE POLICY "Admin catalog media update"
ON storage.objects FOR UPDATE
TO authenticated
USING (
  bucket_id = 'catalog-media' AND (
    ((auth.jwt() -> 'app_metadata' -> 'roles') ? 'ADMIN') OR
    ((auth.jwt() -> 'app_metadata' ->> 'role') = 'ADMIN')
  )
);

CREATE POLICY "Admin catalog media delete"
ON storage.objects FOR DELETE
TO authenticated
USING (
  bucket_id = 'catalog-media' AND (
    ((auth.jwt() -> 'app_metadata' -> 'roles') ? 'ADMIN') OR
    ((auth.jwt() -> 'app_metadata' ->> 'role') = 'ADMIN')
  )
);

-- 4. Bucket: 'delivery-proofs' (Private Read/Write)
-- Couriers and Admins can upload delivery photo evidence
CREATE POLICY "Courier and admin upload delivery proofs"
ON storage.objects FOR INSERT
TO authenticated
WITH CHECK (
  bucket_id = 'delivery-proofs' AND (
    ((auth.jwt() -> 'app_metadata' -> 'roles') ? 'COURIER') OR
    ((auth.jwt() -> 'app_metadata' ->> 'role') = 'COURIER') OR
    ((auth.jwt() -> 'app_metadata' -> 'roles') ? 'ADMIN') OR
    ((auth.jwt() -> 'app_metadata' ->> 'role') = 'ADMIN')
  )
);

-- Delivery proof read access: Admins, Couriers, or Order Customer
CREATE POLICY "Authorized users view delivery proofs"
ON storage.objects FOR SELECT
TO authenticated
USING (
  bucket_id = 'delivery-proofs' AND (
    ((auth.jwt() -> 'app_metadata' -> 'roles') ? 'COURIER') OR
    ((auth.jwt() -> 'app_metadata' ->> 'role') = 'COURIER') OR
    ((auth.jwt() -> 'app_metadata' -> 'roles') ? 'ADMIN') OR
    ((auth.jwt() -> 'app_metadata' ->> 'role') = 'ADMIN') OR
    -- Customer access: when file path starts with their order id
    EXISTS (
      SELECT 1 FROM public.orders o
      WHERE o.customer_id = auth.uid()
        AND (storage.objects.name LIKE 'order_' || o.id::text || '/%' OR storage.objects.name LIKE o.id::text || '/%')
    )
  )
);
