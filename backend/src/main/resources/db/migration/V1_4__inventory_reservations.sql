-- Inventory reservation ledger and concurrency guardrails for checkout/payment windows.

CREATE TABLE IF NOT EXISTS inventory_reservations (
    id             UUID         PRIMARY KEY DEFAULT uuid_generate_v4(),
    reservation_key VARCHAR(100) NOT NULL,
    order_id       UUID         REFERENCES orders(id) ON DELETE SET NULL,
    user_id        UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    variant_id     UUID         NOT NULL REFERENCES product_variants(id) ON DELETE RESTRICT,
    quantity       INT          NOT NULL,
    status         VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    expires_at     TIMESTAMPTZ  NOT NULL,
    consumed_at    TIMESTAMPTZ,
    released_at    TIMESTAMPTZ,
    release_reason VARCHAR(255),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_inventory_res_qty_positive CHECK (quantity > 0),
    CONSTRAINT chk_inventory_res_status_valid CHECK (status IN ('ACTIVE', 'CONSUMED', 'RELEASED', 'EXPIRED')),
    CONSTRAINT uq_inventory_res_key_variant UNIQUE (reservation_key, variant_id)
);

CREATE INDEX IF NOT EXISTS idx_inventory_res_key
    ON inventory_reservations(reservation_key);

CREATE INDEX IF NOT EXISTS idx_inventory_res_order
    ON inventory_reservations(order_id) WHERE order_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_inventory_res_variant_active
    ON inventory_reservations(variant_id) WHERE status = 'ACTIVE';

CREATE INDEX IF NOT EXISTS idx_inventory_res_expiry
    ON inventory_reservations(expires_at) WHERE status = 'ACTIVE';

CREATE INDEX IF NOT EXISTS idx_inventory_res_user
    ON inventory_reservations(user_id);

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE inventory_reservations FROM anon;
    END IF;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE inventory_reservations FROM authenticated;
    END IF;
END $$;

ALTER TABLE inventory_reservations ENABLE ROW LEVEL SECURITY;
