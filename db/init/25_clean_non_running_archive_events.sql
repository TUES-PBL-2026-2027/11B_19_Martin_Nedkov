-- ============================================================================
-- RunHub (RunScore BG) - Migration 25: Clean Non-Running Multi-Year Events
-- ============================================================================
-- Removes non-running events discovered in historical archives (MTB "Спици и
-- бодли", race-walking "Спортно ходене", triathlon "Три Екстрийм", obstacle
-- kids game "Чудобой", duathlon "Ride or Run") and completed past RaceTimingBG
-- stubs that had 0 results due to temporary upstream rate-limiting.
-- ============================================================================

DELETE FROM races
WHERE slug IN (
    'tsns10000mnmsportnoxodenenapista',
    'tsspiciibodli2023', 'tsspiciibodli2024', 'tsspiciibodli2025',
    'tskupatriekstriimplovdiv2023', 'tskupatriekstriimplovdiv2024', 'tskupatriekstriimplovdiv2025',
    'rtbgride-or-run-05-2025'
)
   OR slug LIKE 'tscudoboi%'
   OR name ~* 'спортно ходене|race\s*walk|спици и бодли|три екстрийм|чудобой|ride or run';

DELETE FROM races r
WHERE r.slug LIKE 'rtbg%'
  AND r.status = 'completed'
  AND r.start_date < NOW() - INTERVAL '7 days'
  AND NOT EXISTS (
      SELECT 1
      FROM race_distances rd
      JOIN results res ON res.race_distance_id = rd.id
      WHERE rd.race_id = r.id
  );
