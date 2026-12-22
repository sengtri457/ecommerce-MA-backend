-- ============================================================================
-- MA E-Commerce: Smart Recommendations & View/Event Tracking (V1.10)
-- Apply after: V1_9__analytics_reporting_indexes.sql
-- ============================================================================

-- 1. Authenticated user product views (upsert-on-view; bounded 1 row per user x product)
CREATE TABLE IF NOT EXISTS user_product_views (
    user_id        UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    product_id     INTEGER     NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    view_count     INTEGER     NOT NULL DEFAULT 1,
    last_viewed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, product_id),
    CONSTRAINT chk_user_product_views_count_positive CHECK (view_count >= 1)
);

CREATE INDEX IF NOT EXISTS idx_user_product_views_user_recent
    ON user_product_views (user_id, last_viewed_at DESC);

-- 2. Recommendation engagement telemetry (nullable user_id supports guests)
CREATE TABLE IF NOT EXISTS recommendation_events (
    id                UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id           UUID        NULL REFERENCES users(id) ON DELETE SET NULL,
    session_key       VARCHAR(64) NULL,
    surface           VARCHAR(32) NOT NULL,
    event_type        VARCHAR(32) NOT NULL,
    product_id        INTEGER     NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    source_product_id INTEGER     NULL REFERENCES products(id) ON DELETE SET NULL,
    strategy          VARCHAR(32) NOT NULL,
    position          SMALLINT    NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_rec_events_surface CHECK (
        surface IN ('HOME_FOR_YOU', 'PRODUCT_SIMILAR', 'BAG_CROSS_SELL')
    ),
    CONSTRAINT chk_rec_events_type CHECK (
        event_type IN ('IMPRESSION', 'CLICK', 'ADD_TO_BAG')
    ),
    CONSTRAINT chk_rec_events_position_non_negative CHECK (
        position IS NULL OR position >= 0
    )
);

CREATE INDEX IF NOT EXISTS idx_rec_events_surface_type_created
    ON recommendation_events (surface, event_type, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_rec_events_product_created
    ON recommendation_events (product_id, created_at DESC);

-- 3. PostgREST security & RLS guardrails (matches V1_2__security_and_rls_guardrails.sql)
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE user_product_views, recommendation_events FROM anon;
    END IF;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE user_product_views, recommendation_events FROM authenticated;
    END IF;
END $$;

ALTER TABLE user_product_views ENABLE ROW LEVEL SECURITY;
ALTER TABLE recommendation_events ENABLE ROW LEVEL SECURITY;
