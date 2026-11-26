-- =============================================================================
-- RunHub (RunScore BG) - Migration 12: High-Speed Search Indexes (pg_trgm GIN)
-- Enables sub-10ms Cyrillic/Latin substring ILIKE search on runners & races.
-- Kept separate from trigger DDL to avoid multi-table locks during rolling deploys.
-- 100% idempotent.
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE INDEX IF NOT EXISTS idx_runners_full_name_trgm
    ON runners USING GIN (full_name gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_runners_norm_name_trgm
    ON runners USING GIN (normalized_name gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_runners_club_trgm
    ON runners USING GIN (club gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_runners_city_trgm
    ON runners USING GIN (city gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_races_name_trgm
    ON races USING GIN (name gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_race_series_name_trgm
    ON race_series USING GIN (name gin_trgm_ops);
