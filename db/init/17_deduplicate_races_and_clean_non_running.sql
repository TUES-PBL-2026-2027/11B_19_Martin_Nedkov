-- 17_deduplicate_races_and_clean_non_running.sql
-- Removes any duplicate races sharing the same timing_source_url (e.g. legacy multi-day
-- title duplicates like "Обиколка на Витоша 100км – 27 2026" vs "Обиколка на Витоша 100км 2026")
-- and removes non-running MTB downhill / XCO / triathlon / cycling events.

-- 1. Remove non-running MTB / Downhill / Ride / Triathlon races that slipped past earlier keyword lists
DELETE FROM races
WHERE name ~* '(^|[^a-zа-я0-9])(dh|downhill|enduro|xco|xcm|xsm|last ride|swimrun|велорали|маунтин байк)([^a-zа-я0-9]|$)';

-- 2. Deduplicate races sharing the exact same non-blank timing_source_url
--    Keep the cleaner/shorter slug (and prefer the one with more finished results)
DELETE FROM races
WHERE id IN (
    SELECT id FROM (
        SELECT r.id,
               ROW_NUMBER() OVER (
                   PARTITION BY r.timing_source_url
                   ORDER BY
                       (SELECT COUNT(*) FROM results res
                        JOIN race_distances rd ON rd.id = res.race_distance_id
                        WHERE rd.race_id = r.id) DESC,
                       LENGTH(r.slug) ASC,
                       r.created_at ASC
               ) AS rn
        FROM races r
        WHERE r.timing_source_url IS NOT NULL
          AND TRIM(r.timing_source_url) <> ''
    ) ranked
    WHERE ranked.rn > 1
);
