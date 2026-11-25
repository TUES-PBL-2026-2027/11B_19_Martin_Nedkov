-- =============================================================================
-- RunScore BG - Indexing Optimizations & 100% Foreign-Key Index Coverage
-- =============================================================================

-- 1. Close the remaining unindexed Foreign Key (sync_runs.sync_source_id)
--    and accelerate per-source audit history queries in Timing Hub.
CREATE INDEX IF NOT EXISTS idx_sync_runs_source_started
    ON sync_runs (sync_source_id, started_at DESC);

-- 2. Partial B-Tree index for official finished leaderboards:
--    Excludes registered, dns, dnf, dsq, and live running rows to shrink index size.
CREATE INDEX IF NOT EXISTS idx_results_finished_partial
    ON results (race_distance_id, finish_time_ms ASC)
    WHERE status = 'finished' AND finish_time_ms IS NOT NULL;

-- 3. Composite index for Race Center surface filters (road / trail / track) sorted by date.
CREATE INDEX IF NOT EXISTS idx_races_surface_date
    ON races (surface, start_date DESC);

-- 4. Functional unique index guaranteeing case-insensitive email uniqueness at DB level
--    (replaces the non-unique idx_users_email while preserving identical query plan lookups).
CREATE UNIQUE INDEX IF NOT EXISTS idx_users_email_lower_unique
    ON users (LOWER(email));
DROP INDEX IF EXISTS idx_users_email;
