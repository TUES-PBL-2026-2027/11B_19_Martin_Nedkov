-- ============================================================================
-- RunHub (RunScore BG) - Migration 33: Clean Mislabeled rtbg* 10 km Fallbacks
-- ============================================================================
-- Earlier discovery of RaceTimingBG events defaulted unknown-distance road
-- races to label '10 km' / distance_km = 10.00, polluting official 10K rankings
-- with shorter courses (e.g. ~7-8 km city runs and women's 5 km races).
-- 1. Deletes stale fallback '10 km' rows on rtbg* races that already have other
--    real distance tabs (e.g. rtbgbioderma-womens-run-2025).
-- 2. Relabels remaining fallback '10 km' rows to 'Main Course' (8.00 km) so they
--    stay viewable on their race pages without entering 5K/10K all-time rankings.
-- ============================================================================

-- 1. Delete stale '10 km' fallback distances on rtbg* races that already have other real distances
DELETE FROM race_distances rd
USING races r
WHERE rd.race_id = r.id
  AND r.slug LIKE 'rtbg%'
  AND rd.label = '10 km'
  AND rd.distance_km = 10.00
  AND EXISTS (
      SELECT 1
      FROM sync_sources ss
      WHERE ss.race_distance_id = rd.id
        AND ss.source_url NOT LIKE '%#contest=%'
  )
  AND EXISTS (
      SELECT 1
      FROM race_distances rd2
      WHERE rd2.race_id = r.id
        AND rd2.id <> rd.id
  );

-- 2. Relabel mislabeled single-distance rtbg* fallback '10 km' races to 'Main Course' (8.00 km)
UPDATE race_distances rd
SET label = 'Main Course',
    distance_km = 8.00
FROM races r
WHERE rd.race_id = r.id
  AND r.slug LIKE 'rtbg%'
  AND rd.label = '10 km'
  AND rd.distance_km = 10.00
  AND NOT EXISTS (
      SELECT 1
      FROM race_distances rd2
      WHERE rd2.race_id = r.id
        AND rd2.label = 'Main Course'
  )
  AND (
      r.slug IN (
          'rtbg33ti-memorial-miteto-2025',
          'rtbgyambol-ran-2024',
          'rtbgnovi-pazar-ran-2024',
          'rtbgvidin-ran-2025',
          'rtbgvidin-ran-2024',
          'rtbgdupnitsa-ran-2024',
          'rtbgamusnet-run-2025',
          'rtbgbioderma-womens-run-2024'
      )
      OR (
          r.surface = 'road'
          AND EXISTS (
              SELECT 1
              FROM sync_sources ss
              WHERE ss.race_distance_id = rd.id
                AND ss.source_url NOT LIKE '%#contest=%'
          )
      )
      OR (
          r.surface = 'road'
          AND EXISTS (
              SELECT 1
              FROM results res
              JOIN runners run ON run.id = res.runner_id
              WHERE res.race_distance_id = rd.id
                AND res.status = 'finished'
                AND res.finish_time_ms IS NOT NULL
                AND (
                    (run.gender = 'M' AND res.finish_time_ms < 1740000)
                    OR (run.gender = 'F' AND res.finish_time_ms < 1920000)
                )
          )
      )
  );
