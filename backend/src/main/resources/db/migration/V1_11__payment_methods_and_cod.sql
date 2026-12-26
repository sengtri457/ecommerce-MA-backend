-- Additive migration for dual payment methods (BAKONG_KHQR + CASH_ON_DELIVERY) and runtime toggles.

ALTER TABLE store_settings
    ADD COLUMN IF NOT EXISTS bakong_khqr_enabled      BOOLEAN     NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS cash_on_delivery_enabled BOOLEAN     NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS default_payment_method   VARCHAR(50) NOT NULL DEFAULT 'BAKONG_KHQR';

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_store_settings_default_payment_method') THEN
        ALTER TABLE store_settings
            ADD CONSTRAINT chk_store_settings_default_payment_method
            CHECK (default_payment_method IN ('BAKONG_KHQR', 'CASH_ON_DELIVERY'));
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_store_settings_at_least_one_payment_method') THEN
        ALTER TABLE store_settings
            ADD CONSTRAINT chk_store_settings_at_least_one_payment_method
            CHECK (bakong_khqr_enabled OR cash_on_delivery_enabled);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_orders_payment_method_valid') THEN
        ALTER TABLE orders
            ADD CONSTRAINT chk_orders_payment_method_valid
            CHECK (payment_method IN ('BAKONG_KHQR', 'CASH_ON_DELIVERY'));
    END IF;
END $$;

-- Allow non-KHQR payment records (CASH_ON_DELIVERY) while keeping KHQR fields mandatory for BAKONG_KHQR.
ALTER TABLE payment_transactions
    ALTER COLUMN merchant_account_id DROP NOT NULL,
    ALTER COLUMN khqr_payload DROP NOT NULL,
    ALTER COLUMN khqr_md5 DROP NOT NULL,
    ALTER COLUMN expires_at DROP NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_payment_tx_provider_valid') THEN
        ALTER TABLE payment_transactions
            ADD CONSTRAINT chk_payment_tx_provider_valid
            CHECK (provider IN ('BAKONG_KHQR', 'CASH_ON_DELIVERY'));
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_payment_tx_khqr_fields_required') THEN
        ALTER TABLE payment_transactions
            ADD CONSTRAINT chk_payment_tx_khqr_fields_required
            CHECK (
                provider <> 'BAKONG_KHQR'
                OR (merchant_account_id IS NOT NULL
                    AND khqr_payload IS NOT NULL
                    AND khqr_md5 IS NOT NULL
                    AND expires_at IS NOT NULL)
            );
    END IF;
END $$;
