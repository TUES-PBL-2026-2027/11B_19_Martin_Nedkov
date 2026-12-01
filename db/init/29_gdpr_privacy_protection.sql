-- =============================================================================
-- RunHub (RunScore BG) - Migration 29: GDPR & Privacy Protection
-- 1. Public no-account privacy removal / opt-out requests table & indexes
-- 2. Hide any existing unclaimed runner profiles belonging to minors (<18 years)
-- 100% idempotent: safe to run on both fresh installs (CI) and existing cloud DBs.
-- =============================================================================

CREATE TABLE IF NOT EXISTS privacy_removal_requests (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    runner_id       UUID NOT NULL REFERENCES runners(id) ON DELETE CASCADE,
    requester_name  TEXT NOT NULL,
    requester_email TEXT NOT NULL,
    reason          TEXT,
    status          TEXT NOT NULL DEFAULT 'pending'
                        CHECK (status IN ('pending', 'approved', 'rejected')),
    reviewer_note   TEXT,
    reviewed_by     UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    reviewed_at     TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_privacy_removal_status_created
    ON privacy_removal_requests (status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_privacy_removal_runner_id
    ON privacy_removal_requests (runner_id);

CREATE INDEX IF NOT EXISTS idx_privacy_removal_reviewed_by
    ON privacy_removal_requests (reviewed_by);

CREATE UNIQUE INDEX IF NOT EXISTS idx_privacy_removal_one_pending
    ON privacy_removal_requests (runner_id, LOWER(requester_email))
    WHERE status = 'pending';

-- Hide any existing unclaimed runner profiles whose birth_year indicates a minor (<18)
UPDATE runners
SET is_hidden = TRUE,
    updated_at = NOW()
WHERE is_hidden = FALSE
  AND user_id IS NULL
  AND birth_year IS NOT NULL
  AND birth_year > (EXTRACT(YEAR FROM CURRENT_DATE)::INT - 18);
