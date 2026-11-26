-- =============================================================================
-- RunHub (RunScore BG) - Migration 10: Clean Non-Club Organizer Tags on Runners
-- Removes event platform names (e.g. "5kmrun Bulgaria") mistakenly stored as
-- runner clubs during earlier imports. 100% idempotent.
-- =============================================================================

UPDATE runners
SET club = NULL,
    updated_at = NOW()
WHERE LOWER(TRIM(COALESCE(club, ''))) IN (
    '5kmrun bulgaria',
    '5kmrun',
    'tracksport.live',
    'runbg trail series',
    'raceresult',
    'my.raceresult.com'
);
