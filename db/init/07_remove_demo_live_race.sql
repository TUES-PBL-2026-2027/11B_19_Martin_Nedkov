-- =============================================================================
-- RunHub - Remove Fake Seeded Demo Live Race from Production Calendar
-- =============================================================================

DELETE FROM races
WHERE slug = 'vitosha-100-live-demo';
