-- =============================================================================
-- RunHub (RunScore BG) - Migration 30: Unhide Site Owner Profile (Explicit Consent)
-- Re-enables visibility for the site owner's U18 profile hidden by Migration 29.
-- 100% idempotent.
-- =============================================================================

UPDATE runners
SET is_hidden = FALSE,
    updated_at = NOW()
WHERE is_hidden = TRUE
  AND (
      normalized_name = 'martin nedkov'
      OR normalized_name = 'nedkov martin'
      OR normalized_name LIKE 'martin % nedkov'
  );
