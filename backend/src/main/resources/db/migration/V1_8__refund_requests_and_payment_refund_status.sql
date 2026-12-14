-- Additive migration for customer/admin refund request ledger and REFUNDED payment status.

ALTER TABLE payment_transactions
    DROP CONSTRAINT IF EXISTS chk_payment_tx_status_valid;

ALTER TABLE payment_transactions
    ADD CONSTRAINT chk_payment_tx_status_valid
    CHECK (status IN ('PENDING', 'PAID', 'FAILED', 'EXPIRED', 'REFUNDED'));

CREATE TABLE IF NOT EXISTS refund_requests (
    id                      UUID          PRIMARY KEY DEFAULT uuid_generate_v4(),
    order_id                UUID          NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    payment_transaction_id  UUID          REFERENCES payment_transactions(id) ON DELETE SET NULL,
    customer_id             UUID          NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status                  VARCHAR(20)   NOT NULL DEFAULT 'REQUESTED',
    amount                  NUMERIC(10,2) NOT NULL,
    currency                VARCHAR(3)    NOT NULL DEFAULT 'USD',
    reason                  TEXT          NOT NULL,
    customer_refund_account VARCHAR(120),
    idempotency_key         VARCHAR(100),
    reviewed_by             UUID          REFERENCES users(id) ON DELETE SET NULL,
    reviewed_at             TIMESTAMPTZ,
    review_note             TEXT,
    payout_reference        VARCHAR(128),
    restock_inventory       BOOLEAN       NOT NULL DEFAULT FALSE,
    restocked_at            TIMESTAMPTZ,
    completed_at            TIMESTAMPTZ,
    created_at              TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ   NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_refund_req_amount_positive CHECK (amount > 0),
    CONSTRAINT chk_refund_req_currency_valid  CHECK (currency IN ('USD', 'KHR')),
    CONSTRAINT chk_refund_req_status_valid    CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'COMPLETED'))
);

CREATE INDEX IF NOT EXISTS idx_refund_req_order
    ON refund_requests(order_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_refund_req_customer
    ON refund_requests(customer_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_refund_req_status
    ON refund_requests(status, created_at DESC);

CREATE UNIQUE INDEX IF NOT EXISTS uq_refund_req_active_order
    ON refund_requests(order_id) WHERE status IN ('REQUESTED', 'APPROVED');

CREATE UNIQUE INDEX IF NOT EXISTS uq_refund_req_customer_idempotency
    ON refund_requests(customer_id, idempotency_key) WHERE idempotency_key IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_refund_req_payout_ref
    ON refund_requests(payout_reference) WHERE payout_reference IS NOT NULL;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE refund_requests FROM anon;
    END IF;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE refund_requests FROM authenticated;
    END IF;
END $$;

ALTER TABLE refund_requests ENABLE ROW LEVEL SECURITY;
