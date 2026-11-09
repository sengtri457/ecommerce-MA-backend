-- ===================================================================
-- Supabase Realtime Private Channel Security Policies
-- Migration: 20261109000002_realtime_channel_rls.sql
-- Subsystem: Realtime Telemetry & Courier GPS Streaming
-- Target Schema: realtime
-- Note: Does NOT modify schema 'public' (managed exclusively by Flyway)
-- ===================================================================

DO $$
BEGIN
    -- Ensure realtime schema and messages table exist before applying policies
    IF EXISTS (
        SELECT 1 FROM information_schema.tables 
        WHERE table_schema = 'realtime' AND table_name = 'messages'
    ) THEN
        -- 1. Enable Row Level Security on realtime.messages
        EXECUTE 'ALTER TABLE realtime.messages ENABLE ROW LEVEL SECURITY;';

        -- 2. Drop existing policies for idempotent re-execution
        EXECUTE 'DROP POLICY IF EXISTS "Allow courier and customer to listen to tracking channel" ON realtime.messages;';
        EXECUTE 'DROP POLICY IF EXISTS "Allow assigned courier to broadcast GPS to tracking channel" ON realtime.messages;';

        -- 3. Policy: Channel Subscription (SELECT)
        -- Format of topic: tracking:order:<order_id>
        -- Only order customer, assigned courier, or admin can listen to the private channel
        EXECUTE $policy$
            CREATE POLICY "Allow courier and customer to listen to tracking channel"
            ON realtime.messages
            FOR SELECT
            TO authenticated
            USING (
                (
                    split_part(realtime.topic(), ':', 1) = 'tracking'
                    AND split_part(realtime.topic(), ':', 2) = 'order'
                    AND EXISTS (
                        SELECT 1 FROM public.orders o
                        WHERE o.id::text = split_part(realtime.topic(), ':', 3)
                          AND (o.customer_id = auth.uid() OR o.courier_id = auth.uid())
                    )
                )
                OR (
                    ((auth.jwt() -> 'app_metadata' -> 'roles') ? 'ADMIN')
                    OR ((auth.jwt() -> 'app_metadata' ->> 'role') = 'ADMIN')
                )
            );
        $policy$;

        -- 4. Policy: Channel Broadcast (INSERT)
        -- Only the courier assigned to the specific order (or admin) can broadcast coordinates
        EXECUTE $policy$
            CREATE POLICY "Allow assigned courier to broadcast GPS to tracking channel"
            ON realtime.messages
            FOR INSERT
            TO authenticated
            WITH CHECK (
                (
                    split_part(realtime.topic(), ':', 1) = 'tracking'
                    AND split_part(realtime.topic(), ':', 2) = 'order'
                    AND EXISTS (
                        SELECT 1 FROM public.orders o
                        WHERE o.id::text = split_part(realtime.topic(), ':', 3)
                          AND o.courier_id = auth.uid()
                    )
                )
                OR (
                    ((auth.jwt() -> 'app_metadata' -> 'roles') ? 'ADMIN')
                    OR ((auth.jwt() -> 'app_metadata' ->> 'role') = 'ADMIN')
                )
            );
        $policy$;
    END IF;
END $$;
