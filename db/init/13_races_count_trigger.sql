-- =============================================================================
-- RunHub (RunScore BG) - Migration 13: Add & Backfill runners.races_count
-- Kept separate from the results trigger (Migration 14) so rolling deploys
-- never hold AccessExclusiveLocks on both runners and results simultaneously.
-- 100% idempotent.
-- =============================================================================

ALTER TABLE runners
    ADD COLUMN IF NOT EXISTS races_count INTEGER NOT NULL DEFAULT 0;

UPDATE runners r
SET races_count = COALESCE(sub.cnt, 0)
FROM (
    SELECT runner_id, COUNT(*) FILTER (WHERE status = 'finished')::INTEGER AS cnt
    FROM results
    GROUP BY runner_id
) sub
WHERE r.id = sub.runner_id
  AND r.races_count IS DISTINCT FROM COALESCE(sub.cnt, 0);

CREATE INDEX IF NOT EXISTS idx_runners_directory_fast
    ON runners (is_hidden, races_count DESC, full_name ASC);
