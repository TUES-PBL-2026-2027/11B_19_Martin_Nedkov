-- 21_timed_endurance_ultra_mode.sql
-- Adds first-class Timed / Endurance Ultra support (6h / 12h / 24h / 48h timed runs
-- and Backyard Ultra / Last Man Standing events) where athletes are ranked by total
-- distance achieved / laps completed DESC instead of lowest finish time ASC.

ALTER TABLE race_distances
    ADD COLUMN IF NOT EXISTS ranking_mode TEXT NOT NULL DEFAULT 'time'
        CHECK (ranking_mode IN ('time', 'distance')),
    ADD COLUMN IF NOT EXISTS duration_minutes INTEGER
        CHECK (duration_minutes IS NULL OR duration_minutes > 0);

ALTER TABLE results
    ADD COLUMN IF NOT EXISTS distance_achieved_km NUMERIC(8, 3)
        CHECK (distance_achieved_km IS NULL OR distance_achieved_km >= 0),
    ADD COLUMN IF NOT EXISTS laps_completed INTEGER
        CHECK (laps_completed IS NULL OR laps_completed >= 0);

CREATE INDEX IF NOT EXISTS idx_results_distance_achieved
    ON results (race_distance_id, distance_achieved_km DESC NULLS LAST, laps_completed DESC NULLS LAST, finish_time_ms ASC NULLS LAST)
    WHERE distance_achieved_km IS NOT NULL;

CREATE OR REPLACE VIEW v_runner_pbs AS
SELECT DISTINCT ON (res.runner_id, rd.distance_km)
    run.id AS runner_id,
    run.slug AS runner_slug,
    run.full_name,
    rd.distance_km,
    rd.label AS distance_label,
    res.finish_time_ms AS pb_time_ms,
    format_duration_ms(res.finish_time_ms) AS pb_formatted,
    format_pace_per_km(res.finish_time_ms, rd.distance_km) AS pb_pace_per_km,
    ra.name AS race_name,
    ra.start_date AS achieved_on
FROM results res
JOIN race_distances rd ON rd.id = res.race_distance_id
JOIN races ra ON ra.id = rd.race_id
JOIN runners run ON run.id = res.runner_id
WHERE res.status = 'finished'
  AND res.finish_time_ms IS NOT NULL
  AND rd.ranking_mode = 'time'
  AND run.is_hidden = FALSE
ORDER BY res.runner_id, rd.distance_km, res.finish_time_ms ASC;
