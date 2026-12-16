-- Additive indexes to speed up admin analytics date-range and refund reporting queries.

CREATE INDEX IF NOT EXISTS idx_orders_status_created_at
    ON orders(status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_refund_req_status_completed_at
    ON refund_requests(status, completed_at DESC)
    WHERE status = 'COMPLETED';
