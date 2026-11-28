-- ============================================================================
-- RunHub (RunScore BG) - Migration 28: Clean DSQ / Leftover DNF & Women WR Gate
-- ============================================================================
-- 1. Removes leftover pre-fix DNF/DNS/DSQ/OVT result rows across all races
--    (e.g. "DNF ..." runner names on Buhovo Half 2026, category = 'DNF' on
--    Morning Run Sofia 2025).
-- 2. Enforces Women's World Record pace sanity floor across all time-ranked
--    results (removes Sofia Marathon 2025 Half #1100 Розелин Камбъл DSQ 01:02:28
--    and any other short-course/DSQ women's chip anomalies).
-- 3. Clears pre-fix DNF/incomplete-lap rows on EVN Run 2026, Musala Ekstriim 2026,
--    and TroyanRun 2026 so hardened parsers re-import clean finishers.
-- 4. Removes duplicate 42 km calendar stub tab on Rozova Dolina 2026 (has 42.2 km).
-- ============================================================================

DELETE FROM results res
USING runners run
WHERE res.runner_id = run.id
  AND (
      run.full_name ~* '^\s*(dnf|dns|dsq|dq|ovt)\b|\b(dnf|dns|dsq)\s*$'
      OR res.category ~* '^\s*(dnf|dns|dsq|dq|ovt)\s*$'
  );

DELETE FROM results res
USING race_distances rd, runners run
WHERE res.race_distance_id = rd.id
  AND res.runner_id = run.id
  AND COALESCE(rd.ranking_mode, 'time') = 'time'
  AND res.status = 'finished'
  AND res.finish_time_ms IS NOT NULL
  AND run.gender = 'F'
  AND (
      (rd.distance_km >= 42 AND (res.finish_time_ms / 1000.0) / rd.distance_km < 185)
      OR (rd.distance_km >= 21 AND rd.distance_km < 42 AND (res.finish_time_ms / 1000.0) / rd.distance_km < 179)
      OR (rd.distance_km >= 10 AND rd.distance_km < 21 AND (res.finish_time_ms / 1000.0) / rd.distance_km < 172)
      OR (rd.distance_km >= 4 AND rd.distance_km < 10 AND (res.finish_time_ms / 1000.0) / rd.distance_km < 165)
      OR (rd.distance_km >= 1.8 AND rd.distance_km < 4 AND (res.finish_time_ms / 1000.0) / rd.distance_km < 158)
  );

DELETE FROM results
WHERE race_distance_id IN (
    SELECT rd.id
    FROM race_distances rd
    JOIN races r ON r.id = rd.race_id
    WHERE r.slug IN ('rtbgevn-run-2026', 'tsmusalaekstriim2026', 'tstroyanrun2026')
);

DELETE FROM race_distances
WHERE (race_id, label) IN (
    SELECT r.id, '42 km'
    FROM races r
    WHERE r.slug = 'tsmaratonrozovadolina2026'
      AND EXISTS (SELECT 1 FROM race_distances rd2 WHERE rd2.race_id = r.id AND rd2.label = '42.2 km')
);
