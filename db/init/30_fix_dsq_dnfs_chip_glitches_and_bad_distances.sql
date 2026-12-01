-- ============================================================================
-- RunHub (RunScore BG) - Migration 30: Clean DSQs, DNFs, Chip Glitches &
-- Stale/MTB Distances
-- ============================================================================
-- 1. Removes misclassified Cyrillic MTB ("mtv") routes (e.g. Beyond the Bridge
--    45 km / 63 km MTB).
-- 2. Removes duplicate stale fallback distance tabs where authoritative feeds
--    already provide the true distance (Yambol 8.5k, Lukovit 8.8k, Panagyurishte
--    12k, Rozova Dolina 10.55k/21.1k, Zlatitsa 25k, Plovdiv 1 mile, Baba Marta '23).
-- 3. Clears polluted results on Sofia Marathon 2023-2026, Tech Run 2026 10K,
--    UNIRUN 2026, Tarnovo Ultra 2026, Trakiiski Care 2026, and Kaylaka 2026 so
--    hardened parsers and startup auto-resync re-import clean official finishers.
-- 4. Removes orphaned garbled "BUL ...Male/Female" runner rows from Sofia 2023 10K.
-- ============================================================================

-- 1. Delete misclassified Cyrillic MTB ("mtv") routes
DELETE FROM race_distances rd
USING races r
WHERE rd.race_id = r.id
  AND (
      EXISTS (
          SELECT 1
          FROM sync_sources ss
          WHERE ss.race_distance_id = rd.id
            AND ss.source_url ~* '(^|[/\-_])mtv([/\-_]|$)'
      )
      OR (r.slug = 'tsotviedmostiebeyondthebridge2' AND rd.distance_km >= 40)
  );

-- 2. Remove duplicate stale fallback distance tabs
DELETE FROM race_distances
WHERE (race_id, label) IN (
    SELECT r.id, rd.label
    FROM races r
    JOIN race_distances rd ON rd.race_id = r.id
    WHERE (
        r.slug = 'rtbgyambol-ran-2026'
        AND rd.label = '10 km'
        AND EXISTS (SELECT 1 FROM race_distances rd2 WHERE rd2.race_id = r.id AND rd2.label = '8.5 km')
    )
    OR (
        r.slug = 'rtbgshoseyno-byagane-lukovit-2026'
        AND rd.label = '10 km'
        AND EXISTS (SELECT 1 FROM race_distances rd2 WHERE rd2.race_id = r.id AND rd2.label = '8.8 km')
    )
    OR (
        r.slug = 'rtbgpanagyurishte-ultra-2026'
        AND rd.label = '10 km'
        AND EXISTS (SELECT 1 FROM race_distances rd2 WHERE rd2.race_id = r.id AND rd2.label = '12 km')
    )
    OR (
        r.slug = 'tsmaratonrozovadolina2026'
        AND rd.label = '10 km'
        AND EXISTS (SELECT 1 FROM race_distances rd2 WHERE rd2.race_id = r.id AND rd2.label = '10.55 km')
    )
    OR (
        r.slug = 'tsmaratonrozovadolina2026'
        AND rd.label = '21 km'
        AND EXISTS (SELECT 1 FROM race_distances rd2 WHERE rd2.race_id = r.id AND rd2.label = '21.1 km')
    )
    OR (
        r.slug = 'tszlatitsarun'
        AND rd.label = '23 km'
        AND EXISTS (SELECT 1 FROM race_distances rd2 WHERE rd2.race_id = r.id AND rd2.label = '25 km')
    )
    OR (
        r.slug = 'tssoseinibiaganiiaplovdiv20261mile'
        AND rd.label = '1.609 km'
        AND EXISTS (SELECT 1 FROM race_distances rd2 WHERE rd2.race_id = r.id AND rd2.label = '1.61 km')
    )
    OR (
        r.slug = 'trailseriesbabamartarun23results'
        AND rd.label = '15 km'
    )
);

-- 3. Clear polluted results so hardened parsers & auto-resync re-import clean official finishers
DELETE FROM results
WHERE race_distance_id IN (
    SELECT rd.id
    FROM race_distances rd
    JOIN races r ON r.id = rd.race_id
    WHERE r.slug IN (
        'bgmajorwizz-air-sofia-marathon-2026',
        'bgmajorwizz-air-sofia-marathon-2025',
        'bgmajorwizz-air-sofia-marathon-2023',
        'tsstudentskobiaganeunirun2026',
        'tstarnovoultra2026',
        'tstrakiiskicaremaratoni2026',
        'tskaylakatrailrun2026'
    )
       OR (r.slug = 'bgmajorwizz-air-sofia-marathon-2024' AND rd.label = '10 km')
       OR (r.slug = 'rtbgtech-run-2026' AND rd.label = '10 km')
);

-- 4. Remove orphaned garbled "BUL ...Male/Female" runner records from Sofia 2023 10K
DELETE FROM runners run
WHERE (run.full_name ~ '^BUL .+Male$' OR run.full_name ~ '^BUL .+Female$')
  AND run.user_id IS NULL
  AND NOT EXISTS (
      SELECT 1
      FROM results res
      WHERE res.runner_id = run.id
  );
