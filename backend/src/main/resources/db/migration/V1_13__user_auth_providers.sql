-- Track primary auth provider and linked Supabase Auth providers on public.users.
-- Existing rows default cleanly to EMAIL for zero-downtime backward compatibility.
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS auth_provider VARCHAR(30) NOT NULL DEFAULT 'EMAIL',
    ADD COLUMN IF NOT EXISTS linked_providers VARCHAR(255) NOT NULL DEFAULT 'EMAIL';

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_users_auth_provider_valid') THEN
        ALTER TABLE users
            ADD CONSTRAINT chk_users_auth_provider_valid
            CHECK (auth_provider IN ('EMAIL', 'GOOGLE', 'OTHER'));
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_users_linked_providers_non_blank') THEN
        ALTER TABLE users
            ADD CONSTRAINT chk_users_linked_providers_non_blank
            CHECK (char_length(trim(linked_providers)) > 0);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_users_auth_provider ON users(auth_provider);
