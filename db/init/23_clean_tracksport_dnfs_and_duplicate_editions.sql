-- 23_clean_tracksport_dnfs_and_duplicate_editions.sql
-- 1. Removes race-walking event (спортно ходене) from running results.
-- 2. Deduplicates same-day editions in the same race_series (e.g. Kalendar Byagane + Tracksport
--    both discovering the same upcoming event on the same date), preferring races with results or
--    real timing sources over passive kb* calendar stubs.
-- 3. Clears DNF-polluted results from affected Tracksport.Live trail/ultra races so they re-sync
--    cleanly with only verified finishers (excluding class="results-tr dnf").

DELETE FROM races
WHERE slug = 'tsns10000mnmsportnoxodenenapista'
   OR name ~* 'спортно ходене|race\s*walk';

-- Deduplicate same-series same-day editions (keep highest finisher count, then non-kb* timing source)
WITH ranked_editions AS (
    SELECT r.id,
           ROW_NUMBER() OVER (
               PARTITION BY r.series_id, r.start_date::date
               ORDER BY (
                   SELECT COUNT(*)
                   FROM race_distances rd
                   JOIN results res ON res.race_distance_id = rd.id
                   WHERE rd.race_id = r.id
               ) DESC,
               CASE WHEN r.slug LIKE 'kb%' THEN 1 ELSE 0 END ASC,
               r.updated_at DESC
           ) AS rn
    FROM races r
    WHERE r.series_id IS NOT NULL
)
DELETE FROM races
WHERE id IN (SELECT id FROM ranked_editions WHERE rn > 1);

-- Reset DNF-polluted Tracksport results so they cleanly re-import with ONLY verified finishers
DELETE FROM results
WHERE race_distance_id IN (
    SELECT rd.id
    FROM race_distances rd
    JOIN races r ON r.id = rd.race_id
    WHERE r.slug IN (
        'tsdecathlonpersenkultra2026',
        'tsk3ultra2026',
        'tstroyanrun2026',
        'tssalomonvitoshatrail2026',
        'tsbalkaniadabalkaniada2026',
        'tstriglavskyrun2026',
        'tselenatrailrun2026',
        'tsasenovgradskibairi2026',
        'tsmisionistrail2026',
        'tszlatitsarun',
        'tstepedzambore2026tepejambore',
        'tsslaveeviplaniniultra2026',
        'tssumenskoplato2026'
    )
);
