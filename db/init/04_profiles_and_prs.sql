-- =============================================================================
-- RunScore BG - Athlete Profiles, Verified PRs, Strava OAuth & Real 5kmrun Sync
-- =============================================================================

ALTER TABLE runners
    ADD COLUMN IF NOT EXISTS bio TEXT,
    ADD COLUMN IF NOT EXISTS strava_athlete_id BIGINT UNIQUE,
    ADD COLUMN IF NOT EXISTS strava_access_token TEXT,
    ADD COLUMN IF NOT EXISTS strava_refresh_token TEXT,
    ADD COLUMN IF NOT EXISTS strava_token_expires_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS strava_connected_at TIMESTAMPTZ;

CREATE TABLE IF NOT EXISTS personal_records (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    runner_id            UUID NOT NULL REFERENCES runners(id) ON DELETE CASCADE,
    distance_label       TEXT NOT NULL,
    distance_km          NUMERIC(6, 2) NOT NULL CHECK (distance_km > 0),
    time_ms              BIGINT NOT NULL CHECK (time_ms > 0),
    achieved_date        DATE NOT NULL,
    event_name           TEXT,
    verification_source  TEXT NOT NULL
                             CHECK (verification_source IN ('official_race', 'strava', 'self_reported')),
    proof_url            TEXT,
    external_activity_id TEXT,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (runner_id, verification_source, external_activity_id)
);

CREATE INDEX IF NOT EXISTS idx_personal_records_runner ON personal_records (runner_id, distance_km);

-- Seed a real Bulgarian 5kmrun event (Sofia Zapaden Park #393, 21.11.2026)
-- connected directly to the live public results page on app.5kmrun.bg!
INSERT INTO races (slug, name, city, region, start_date, surface, status, organizer_name, website_url, timing_source_url)
VALUES (
    '5kmrun-zapaden-park-393',
    '5kmrun Западен парк #393',
    'Sofia',
    'Sofia-grad',
    '2026-11-21 09:00:00+02',
    'road',
    'completed',
    '5kmrun Bulgaria',
    'https://5kmrun.bg',
    'https://app.5kmrun.bg/5kmrun/result/3426'
)
ON CONFLICT (slug) DO NOTHING;

INSERT INTO race_distances (race_id, label, distance_km, elevation_gain_m, start_time)
SELECT r.id, '5 km', 5.00, 40, '2026-11-21 09:00:00+02'
FROM races r
WHERE r.slug = '5kmrun-zapaden-park-393'
ON CONFLICT (race_id, label) DO NOTHING;

INSERT INTO sync_sources (race_distance_id, provider_key, source_url, enabled, poll_interval_seconds)
SELECT rd.id, '5kmrun', 'https://app.5kmrun.bg/5kmrun/result/3426', FALSE, 300
FROM race_distances rd
JOIN races r ON r.id = rd.race_id
WHERE r.slug = '5kmrun-zapaden-park-393' AND rd.label = '5 km'
ON CONFLICT (race_distance_id, provider_key) DO NOTHING;
