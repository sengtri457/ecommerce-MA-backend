-- Add per-customer order idempotency key for safe checkout retries.

ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(100);

CREATE UNIQUE INDEX IF NOT EXISTS uq_orders_customer_idempotency_key
    ON orders(customer_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
