-- ============================================================================
-- RunHub (RunScore BG) - Migration 24: Reset Truncated MYLAPS Sporthive Results
-- ============================================================================
-- MYLAPS Sporthive's /participants endpoint uses Spring Data pagination (?page=0,
-- 10 items per page) and ignores ?count=150&offset=0. Previously only the first
-- 10 finishers were imported per distance for Marathon Varna, Marathon Stara
-- Zagora, and Marathon Burgas.
--
-- Clear results ONLY for mylaps-sporthive distances that have <= 15 results so
-- the fixed SporthiveFeedProvider re-imports the complete finisher rosters
-- (500-1,000+ runners per distance) on the next sync/backfill.
-- ============================================================================

WITH truncated_sporthive_distances AS (
    SELECT ss.race_distance_id
    FROM sync_sources ss
    LEFT JOIN results res ON res.race_distance_id = ss.race_distance_id
    WHERE ss.provider_key = 'mylaps-sporthive'
    GROUP BY ss.race_distance_id
    HAVING COUNT(res.id) BETWEEN 1 AND 15
)
DELETE FROM results
WHERE race_distance_id IN (SELECT race_distance_id FROM truncated_sporthive_distances);

WITH truncated_sporthive_distances AS (
    SELECT ss.race_distance_id
    FROM sync_sources ss
    LEFT JOIN results res ON res.race_distance_id = ss.race_distance_id
    WHERE ss.provider_key = 'mylaps-sporthive'
    GROUP BY ss.race_distance_id
    HAVING COUNT(res.id) = 0
)
DELETE FROM race_registrations
WHERE race_distance_id IN (SELECT race_distance_id FROM truncated_sporthive_distances);
