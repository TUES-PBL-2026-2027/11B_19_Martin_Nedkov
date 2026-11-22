-- =============================================================================
-- RunScore BG - Automation Schema (Sync Sources & Sync Audit Logs)
-- Supports Spring @Scheduled automated polling & pluggable TimingFeedProviders
-- =============================================================================

CREATE TABLE IF NOT EXISTS sync_sources (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    race_distance_id      UUID NOT NULL REFERENCES race_distances(id) ON DELETE CASCADE,
    provider_key          TEXT NOT NULL,
    source_url            TEXT,
    enabled               BOOLEAN NOT NULL DEFAULT FALSE,
    poll_interval_seconds INTEGER NOT NULL DEFAULT 15 CHECK (poll_interval_seconds >= 5),
    last_synced_at        TIMESTAMPTZ,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (race_distance_id, provider_key)
);

CREATE TABLE IF NOT EXISTS sync_runs (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    sync_source_id    UUID NOT NULL REFERENCES sync_sources(id) ON DELETE CASCADE,
    trigger_type      TEXT NOT NULL CHECK (trigger_type IN ('scheduled', 'manual')),
    status            TEXT NOT NULL CHECK (status IN ('success', 'failed', 'skipped')),
    records_processed INTEGER NOT NULL DEFAULT 0,
    message           TEXT,
    started_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    finished_at       TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_sync_sources_enabled ON sync_sources (enabled, last_synced_at);
CREATE INDEX IF NOT EXISTS idx_sync_runs_started_at ON sync_runs (started_at DESC);

-- Seed a ready-to-demo automated live feed source for Vitosha 100 (Live Demo)
-- Disabled by default until toggled ON in Timing Hub -> Auto-Sync Engine
INSERT INTO sync_sources (race_distance_id, provider_key, source_url, enabled, poll_interval_seconds)
SELECT rd.id, 'demo-live-sim', NULL, FALSE, 15
FROM race_distances rd
JOIN races r ON r.id = rd.race_id
WHERE r.slug = 'vitosha-100-live-demo'
ON CONFLICT (race_distance_id, provider_key) DO NOTHING;
