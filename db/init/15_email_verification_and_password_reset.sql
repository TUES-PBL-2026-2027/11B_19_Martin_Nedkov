-- 15_email_verification_and_password_reset.sql
-- Adds email verification status on users (grandfathering pre-existing accounts once)
-- and a dedicated 3NF auth_tokens table for hashed, single-use, time-limited
-- email verification & password reset codes (100% FK index coverage).

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'users'
          AND column_name = 'email_verified'
    ) THEN
        ALTER TABLE users
            ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE,
            ADD COLUMN email_verified_at TIMESTAMPTZ;

        -- Existing accounts created prior to email verification rollout stay verified
        UPDATE users
        SET email_verified = TRUE,
            email_verified_at = COALESCE(created_at, NOW());
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS auth_tokens (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_type  TEXT NOT NULL CHECK (token_type IN ('email_verify', 'password_reset')),
    code_hash   TEXT NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_auth_tokens_user_type
    ON auth_tokens (user_id, token_type, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_auth_tokens_active_hash
    ON auth_tokens (code_hash)
    WHERE used_at IS NULL;
