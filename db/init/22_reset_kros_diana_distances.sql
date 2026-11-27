-- 22_reset_kros_diana_distances.sql
-- Resets mis-mapped distance buckets for Крос "Диана"-Ямбол (2025 & 2026), where 2x2.5 km (5 km)
-- Senior/Mass Start contests and 1 km / 1.5 km U16 contests were previously merged under "2 km".
-- DatabaseBootstrapInitializer automatically re-syncs these empty completed RaceTimingBG editions
-- with exact 1 / 1.5 / 2 / 3 / 5 km distances on startup.

DELETE FROM race_distances
WHERE race_id IN (
    SELECT id FROM races
    WHERE slug IN ('rtbgkros-dianayambol-2026', 'rtbgkros-dianayambol-2025')
);
