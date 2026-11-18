-- =============================================================================
-- RunScore BG - Example SQL Queries (Dev & School DB Demo)
-- =============================================================================

-- 1. Race Calendar: All races with available distances
SELECT
    r.status,
    r.start_date::DATE AS race_date,
    r.name,
    r.city,
    r.surface,
    STRING_AGG(rd.label, ', ' ORDER BY rd.distance_km) AS distances
FROM races r
LEFT JOIN race_distances rd ON rd.race_id = r.id
GROUP BY r.id
ORDER BY
    CASE r.status WHEN 'live' THEN 0 WHEN 'upcoming' THEN 1 ELSE 2 END,
    r.start_date ASC;

-- 2. Official Leaderboard for Sofia Marathon 21.1 km
SELECT
    overall_rank,
    bib_number,
    runner_name,
    gender,
    gender_rank,
    category,
    club,
    finish_time_formatted,
    pace_per_km
FROM v_race_leaderboard
WHERE race_slug = 'sofia-marathon-2026'
  AND distance_label = '21.1 km'
ORDER BY overall_rank ASC NULLS LAST;

-- 3. Live Standings for Vitosha 100
SELECT
    live_rank,
    bib_number,
    runner_name,
    club,
    last_checkpoint_name,
    last_checkpoint_km,
    elapsed_formatted,
    current_pace_per_km
FROM v_live_standings
WHERE race_slug = 'vitosha-100-live-demo'
ORDER BY live_rank ASC;

-- 4. Search Runner (works with Latin normalized_name or Cyrillic full_name)
SELECT id, slug, full_name, club, city
FROM runners
WHERE normalized_name ILIKE '%ivan%'
   OR full_name ILIKE '%Иван%';

-- 5. Runner Personal Bests (PBs)
SELECT
    full_name,
    distance_label,
    pb_formatted,
    pb_pace_per_km,
    race_name,
    achieved_on::DATE AS achieved_date
FROM v_runner_pbs
ORDER BY full_name, distance_km;

-- 6. Club Activity Leaderboard (Aggregate + GROUP BY)
SELECT
    COALESCE(run.club, 'Independent') AS club,
    COUNT(DISTINCT run.id) AS active_runners,
    COUNT(res.id) FILTER (WHERE res.status = 'finished') AS finished_races,
    ROUND(SUM(rd.distance_km) FILTER (WHERE res.status = 'finished'), 1) AS total_km_raced
FROM runners run
LEFT JOIN results res ON res.runner_id = run.id
LEFT JOIN race_distances rd ON rd.id = res.race_distance_id
WHERE run.is_hidden = FALSE
GROUP BY COALESCE(run.club, 'Independent')
ORDER BY total_km_raced DESC NULLS LAST;
