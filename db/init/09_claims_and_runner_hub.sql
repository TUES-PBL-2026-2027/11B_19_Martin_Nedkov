-- =============================================================================
-- RunHub (RunScore BG) - Migration 09: Profile Claim Requests Queue &
-- Runner Disambiguation Index
-- 100% idempotent: safe to run on both fresh installs (CI) and existing cloud DBs.
-- =============================================================================

-- 1. Profile Claim Requests (audit trail for GPX / bib claims + manual admin approval queue)
CREATE TABLE IF NOT EXISTS claim_requests (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    runner_id      UUID NOT NULL REFERENCES runners(id) ON DELETE CASCADE,
    user_id        UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    method         TEXT NOT NULL CHECK (method IN ('gpx_upload', 'bib_verify', 'manual_review')),
    status         TEXT NOT NULL DEFAULT 'pending'
                       CHECK (status IN ('pending', 'approved', 'rejected')),
    proof_summary  TEXT,
    reviewer_note  TEXT,
    reviewed_by    UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    reviewed_at    TIMESTAMPTZ
);

-- 100% FK index coverage + queue sorting + duplicate pending guard
CREATE INDEX IF NOT EXISTS idx_claim_requests_status_created
    ON claim_requests (status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_claim_requests_runner_id
    ON claim_requests (runner_id);

CREATE INDEX IF NOT EXISTS idx_claim_requests_user_id
    ON claim_requests (user_id);

CREATE INDEX IF NOT EXISTS idx_claim_requests_reviewed_by
    ON claim_requests (reviewed_by);

CREATE UNIQUE INDEX IF NOT EXISTS idx_claim_requests_one_pending_per_pair
    ON claim_requests (runner_id, user_id)
    WHERE status = 'pending';

-- 2. Composite index to accelerate disambiguated runner matching during race imports
CREATE INDEX IF NOT EXISTS idx_runners_norm_gender_birth
    ON runners (normalized_name, gender, birth_year);
