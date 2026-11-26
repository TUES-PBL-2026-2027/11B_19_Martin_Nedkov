-- 16_reset_mixed_raceresult_distances.sql
-- Cleans up previously mixed multi-contest my.raceresult.com distances and legacy duplicate
-- RaceTimingBG slugs so the fixed contest-isolated RaceResult parser cleanly re-imports every
-- distance (e.g. Balkan Cross Country Championships 4 km / 6 km / 8 km / 10 km).

-- 1. Remove legacy duplicate / dirty-title RaceTimingBG races (CASCADE clears their distances & results)
DELETE FROM races
WHERE slug IN (
    'rtbgbalkan-cross-country-championships-14112026-results',
    'rtbgmaraton-kalandzha-23-2026',
    'rtbgvarshets-ultra-04-2026',
    'rtbgobb-vertical-run-27102026-rezultati'
);

-- 2. Clear potentially mixed results on multi-distance RaceTimingBG races so startup discovery
-- re-syncs each distance cleanly using strict contest filtering
DELETE FROM results
WHERE race_distance_id IN (
    SELECT rd.id
    FROM race_distances rd
    JOIN races r ON r.id = rd.race_id
    WHERE r.slug LIKE 'rtbg%'
      AND r.status = 'completed'
      AND (
          (SELECT COUNT(*) FROM race_distances rd2 WHERE rd2.race_id = r.id) > 1
          OR r.surface = 'cross_country'
      )
);
