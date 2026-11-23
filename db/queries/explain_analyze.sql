-- =============================================================================
-- RunScore BG - PostgreSQL EXPLAIN (ANALYZE, BUFFERS) Query Benchmark Script
-- Run during database defense:
--   Get-Content db/queries/explain_analyze.sql | docker exec -i runscore_bg_postgres psql -U runscore -d runscore_bg
-- =============================================================================

-- Ensure planner statistics are up to date before analyzing execution plans
ANALYZE;

-- 1. Race Calendar Filter by Status & Date (targets idx_races_status_date)
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, slug, name, city, start_date, surface, status
FROM races
WHERE status = 'completed'
ORDER BY start_date DESC;

-- 2. Runner Lookup by Transliterated Name (targets idx_runners_normalized_name)
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, slug, full_name, normalized_name, club
FROM runners
WHERE normalized_name = 'ivan petrov'
  AND is_hidden = FALSE;

-- 3. Official Leaderboard View with Window Functions (RANK() OVER PARTITION BY)
EXPLAIN (ANALYZE, BUFFERS)
SELECT overall_rank, bib_number, runner_name, finish_time_formatted, pace_per_km
FROM v_race_leaderboard
WHERE race_slug = 'sofia-marathon-2026'
  AND distance_label = '21.1 km'
ORDER BY overall_rank ASC NULLS LAST;

-- 4. Live Checkpoint Standings View (DISTINCT ON + idx_split_events_checkpoint_id)
EXPLAIN (ANALYZE, BUFFERS)
SELECT live_rank, bib_number, runner_name, last_checkpoint_name, elapsed_formatted
FROM v_live_standings
WHERE race_slug = 'vitosha-100-live-demo'
ORDER BY live_rank ASC;

-- 5. Runner Personal Bests View (targets idx_results_runner_id)
EXPLAIN (ANALYZE, BUFFERS)
SELECT distance_label, pb_formatted, pb_pace_per_km, race_name, achieved_on
FROM v_runner_pbs
WHERE runner_slug = 'ivan-petrov-1994'
ORDER BY distance_km ASC;
