-- Auditable payment transaction ledger and replay protection for Bakong KHQR payments.

CREATE TABLE IF NOT EXISTS payment_transactions (
    id                         UUID          PRIMARY KEY DEFAULT uuid_generate_v4(),
    order_id                   UUID          NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    provider                   VARCHAR(30)   NOT NULL DEFAULT 'BAKONG_KHQR',
    status                     VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    amount                     NUMERIC(10,2) NOT NULL,
    currency                   VARCHAR(3)    NOT NULL,
    exchange_rate              NUMERIC(8,2)  NOT NULL,
    merchant_account_id        VARCHAR(100)  NOT NULL,
    bill_number                VARCHAR(32)   NOT NULL,
    khqr_payload               TEXT          NOT NULL,
    khqr_md5                   VARCHAR(32)   NOT NULL UNIQUE,
    khqr_deep_link             TEXT,
    provider_transaction_id    VARCHAR(128),
    expires_at                 TIMESTAMPTZ   NOT NULL,
    verified_at                TIMESTAMPTZ,
    failed_at                  TIMESTAMPTZ,
    failure_reason             VARCHAR(255),
    redacted_provider_metadata TEXT,
    created_at                 TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at                 TIMESTAMPTZ   NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_payment_tx_amount_positive   CHECK (amount > 0),
    CONSTRAINT chk_payment_tx_exchange_positive CHECK (exchange_rate > 0),
    CONSTRAINT chk_payment_tx_status_valid      CHECK (status IN ('PENDING', 'PAID', 'FAILED', 'EXPIRED')),
    CONSTRAINT chk_payment_tx_currency_valid    CHECK (currency IN ('USD', 'KHR'))
);

CREATE INDEX IF NOT EXISTS idx_payment_tx_order
    ON payment_transactions(order_id, created_at DESC);

CREATE UNIQUE INDEX IF NOT EXISTS uq_payment_tx_active_pending_order
    ON payment_transactions(order_id) WHERE status = 'PENDING';

CREATE UNIQUE INDEX IF NOT EXISTS uq_payment_tx_provider_tx_id
    ON payment_transactions(provider_transaction_id) WHERE provider_transaction_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_payment_tx_pending_expiry
    ON payment_transactions(expires_at) WHERE status = 'PENDING';

CREATE TABLE IF NOT EXISTS payment_status_history (
    id          UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    payment_id  UUID        NOT NULL REFERENCES payment_transactions(id) ON DELETE CASCADE,
    from_status VARCHAR(20),
    to_status   VARCHAR(20) NOT NULL,
    source      VARCHAR(40) NOT NULL,
    note        TEXT,
    changed_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_payment_status_history_payment
    ON payment_status_history(payment_id, changed_at DESC);

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE payment_transactions FROM anon;
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE payment_status_history FROM anon;
    END IF;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE payment_transactions FROM authenticated;
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE payment_status_history FROM authenticated;
    END IF;
END $$;

ALTER TABLE payment_transactions ENABLE ROW LEVEL SECURITY;
ALTER TABLE payment_status_history ENABLE ROW LEVEL SECURITY;
