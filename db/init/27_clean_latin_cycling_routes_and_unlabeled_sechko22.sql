-- ============================================================================
-- RunHub (RunScore BG) - Migration 27: Remove Latin-Slug Cycling Routes
-- ============================================================================
-- Removes cycling distances whose Tracksport route URL used Latin "koloezdene"
-- (Шуменско плато 23/35 km & Асеновградски баири 20/43 km) and Malak Sechko 22
-- (whose upstream HTML has no distance headers separating its short/long tables).
-- ============================================================================

DELETE FROM race_distances
WHERE id IN (
    SELECT ss.race_distance_id
    FROM sync_sources ss
    WHERE ss.source_url ~* 'koloezd|kolokros|emtb|e-mtb'
);

DELETE FROM races
WHERE slug = 'trailseriesmalaksechkorun22results';
