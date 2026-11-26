-- =============================================================================
-- RunHub (RunScore BG) - Migration 08: Race Series, Multi-Year Editions &
-- Cross Country Surface Support + Non-Running Event Cleanup
-- 100% idempotent: safe to run on both fresh installs (CI) and existing cloud DBs.
-- =============================================================================

-- 1. Expand races.surface CHECK constraint to include 'cross_country'
DO $$
DECLARE
    constraint_name TEXT;
BEGIN
    FOR constraint_name IN
        SELECT conname
        FROM pg_constraint
        WHERE conrelid = 'public.races'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) ILIKE '%surface%'
    LOOP
        EXECUTE format('ALTER TABLE races DROP CONSTRAINT %I', constraint_name);
    END LOOP;
END $$;

ALTER TABLE races
    ADD CONSTRAINT races_surface_check
    CHECK (surface IN ('road', 'trail', 'track', 'cross_country'));

-- 2. Create race_series parent table (1:N -> races yearly/recurring editions)
CREATE TABLE IF NOT EXISTS race_series (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    slug           TEXT NOT NULL UNIQUE,
    name           TEXT NOT NULL,
    city           TEXT NOT NULL,
    region         TEXT,
    surface        TEXT NOT NULL CHECK (surface IN ('road', 'trail', 'track', 'cross_country')),
    organizer_name TEXT,
    website_url    TEXT,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_race_series_surface_city
    ON race_series (surface, city);

-- 3. Link races -> race_series (nullable FK, ON DELETE SET NULL) & edition_year
ALTER TABLE races
    ADD COLUMN IF NOT EXISTS series_id UUID REFERENCES race_series(id) ON DELETE SET NULL;

ALTER TABLE races
    ADD COLUMN IF NOT EXISTS edition_year INTEGER CHECK (edition_year IS NULL OR edition_year BETWEEN 1950 AND 2100);

CREATE INDEX IF NOT EXISTS idx_races_series_year
    ON races (series_id, start_date DESC);

-- 4. Remove dirty mixed-sport / cycling-only races previously imported before pace/route guards
DELETE FROM races
WHERE slug ILIKE '%bike%'
   OR slug ILIKE '%cycling%'
   OR slug ILIKE '%duatlon%'
   OR slug ILIKE '%duathlon%'
   OR slug ILIKE '%triathlon%'
   OR name ~* '(^|[^a-zа-я0-9])(bike|e-bike|mtb|cycling|duatlon|duathlon|дуатлон|triathlon|триатлон|вело|колоезд)';

-- 5. Backfill edition_year for existing races
UPDATE races
SET edition_year = EXTRACT(YEAR FROM start_date)::INTEGER
WHERE edition_year IS NULL;

-- 6. Backfill race_series rows and link unlinked races (Java reconciler also aligns Cyrillic slugs on startup)
WITH derived AS (
    SELECT
        r.id AS race_id,
        TRIM(BOTH '-' FROM REGEXP_REPLACE(
            REGEXP_REPLACE(
                REGEXP_REPLACE(r.slug, '-(?:19|20)\d{2}(?:-\d{2}-\d{2})?$', '', 'i'),
                '-\d{2,4}$', '', 'i'
            ),
            '-+', '-', 'g'
        )) AS derived_slug,
        TRIM(REGEXP_REPLACE(
            REGEXP_REPLACE(
                r.name,
                '\s*(?:бягане\s*)?(?:№|#)\s*\d+\s*$', '', 'i'
            ),
            '\s*(?:[''’]\d{2}|(?:19|20)\d{2})\s*$', '', 'i'
        )) AS derived_name,
        r.city,
        r.region,
        r.surface,
        r.organizer_name,
        r.website_url
    FROM races r
    WHERE r.series_id IS NULL
),
normalized AS (
    SELECT
        race_id,
        CASE WHEN derived_slug = '' THEN 'race-' || LEFT(race_id::TEXT, 8) ELSE derived_slug END AS series_slug,
        CASE WHEN derived_name = '' THEN 'Race' ELSE derived_name END AS series_name,
        city,
        region,
        surface,
        organizer_name,
        website_url
    FROM derived
),
inserted_series AS (
    INSERT INTO race_series (slug, name, city, region, surface, organizer_name, website_url)
    SELECT DISTINCT ON (series_slug)
        series_slug,
        series_name,
        city,
        region,
        surface,
        organizer_name,
        website_url
    FROM normalized
    ORDER BY series_slug
    ON CONFLICT (slug) DO NOTHING
    RETURNING id, slug
)
UPDATE races r
SET series_id = rs.id
FROM normalized n
JOIN race_series rs ON rs.slug = n.series_slug
WHERE r.id = n.race_id
  AND r.series_id IS NULL;
