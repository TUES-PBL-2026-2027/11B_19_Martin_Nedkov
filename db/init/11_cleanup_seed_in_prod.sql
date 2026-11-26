-- =============================================================================
-- RunHub (RunScore BG) - Migration 11: Remove Sample Seed Races in Populated DBs
-- Removes demo/sample seed entries from 02_seed.sql ONLY when real discovered
-- races are present (> 20 races), keeping minimal CI/local seed DBs intact.
-- =============================================================================

DO $$
DECLARE
    total_races INTEGER;
BEGIN
    SELECT COUNT(*) INTO total_races FROM races;
    IF total_races > 20 THEN
        DELETE FROM races
        WHERE slug IN (
            '5kmrun-yuzhen-park-612',
            '5kmrun-zapaden-park-393',
            'sofia-marathon-2026',
            'plovdiv-half-marathon-2027',
            'pirin-ultra-2027'
        );

        -- Remove any unclaimed sample seed runners that now have zero results
        DELETE FROM runners r
        WHERE r.user_id IS NULL
          AND r.slug IN (
              'ivan-petrov-1994',
              'elena-dimitrova-1996',
              'georgi-stoyanov-1991',
              'maria-nikolova-1999',
              'martin-nedkov-2009',
              'dimitar-kolev-1988',
              'kalina-todorova-1993'
          )
          AND NOT EXISTS (SELECT 1 FROM results res WHERE res.runner_id = r.id);

        -- Clean up any now-empty race_series rows
        DELETE FROM race_series rs
        WHERE NOT EXISTS (SELECT 1 FROM races r WHERE r.series_id = rs.id);
    END IF;
END $$;
