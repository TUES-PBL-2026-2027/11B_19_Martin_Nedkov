-- =============================================================================
-- RunScore BG - PostgreSQL Schema (v1)
-- Unified race calendar, live checkpoint standings, final results & runner PBs
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- -----------------------------------------------------------------------------
-- 1. RACES
-- Top-level running events in Bulgaria (road, trail, track)
-- -----------------------------------------------------------------------------
CREATE TABLE races (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    slug               TEXT NOT NULL UNIQUE,
    name               TEXT NOT NULL,
    city               TEXT NOT NULL,
    region             TEXT,
    start_date         TIMESTAMPTZ NOT NULL,
    surface            TEXT NOT NULL CHECK (surface IN ('road', 'trail', 'track')),
    status             TEXT NOT NULL DEFAULT 'upcoming'
                           CHECK (status IN ('upcoming', 'live', 'completed', 'cancelled')),
    organizer_name     TEXT,
    website_url        TEXT,
    registration_url   TEXT,
    timing_source_url  TEXT,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- -----------------------------------------------------------------------------
-- 2. RACE DISTANCES
-- Individual distances within an event (e.g. 5km, 10km, 21.1km, 42.2km, 100km)
-- -----------------------------------------------------------------------------
CREATE TABLE race_distances (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    race_id            UUID NOT NULL REFERENCES races(id) ON DELETE CASCADE,
    label              TEXT NOT NULL,
    distance_km        NUMERIC(6, 2) NOT NULL CHECK (distance_km > 0),
    elevation_gain_m   INTEGER NOT NULL DEFAULT 0 CHECK (elevation_gain_m >= 0),
    start_time         TIMESTAMPTZ,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (race_id, label)
);

-- -----------------------------------------------------------------------------
-- 3. RUNNERS
-- Unified runner profiles across different Bulgarian races and timing providers
-- -----------------------------------------------------------------------------
CREATE TABLE runners (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    slug               TEXT NOT NULL UNIQUE,
    full_name          TEXT NOT NULL,
    -- Lowercased Latin transliteration for matching Cyrillic & Latin race exports
    normalized_name    TEXT NOT NULL,
    gender             TEXT NOT NULL CHECK (gender IN ('M', 'F', 'Other')),
    birth_year         INTEGER CHECK (birth_year BETWEEN 1920 AND 2025),
    city               TEXT,
    club               TEXT,
    -- GDPR & profile claiming
    is_hidden          BOOLEAN NOT NULL DEFAULT FALSE,
    claimed_at         TIMESTAMPTZ,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- -----------------------------------------------------------------------------
-- 4. RESULTS
-- One entry per runner per race distance (registered, running, finished, dnf)
-- -----------------------------------------------------------------------------
CREATE TABLE results (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    race_distance_id   UUID NOT NULL REFERENCES race_distances(id) ON DELETE CASCADE,
    runner_id          UUID NOT NULL REFERENCES runners(id) ON DELETE RESTRICT,
    bib_number         TEXT,
    status             TEXT NOT NULL DEFAULT 'registered'
                           CHECK (status IN ('registered', 'running', 'finished', 'dnf', 'dns', 'dsq')),
    -- Milliseconds allow exact sorting & formatting without floating-point errors
    finish_time_ms     BIGINT CHECK (finish_time_ms IS NULL OR finish_time_ms > 0),
    category           TEXT, -- e.g. 'M20-29', 'F30-39', 'U18'
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (race_distance_id, runner_id),
    UNIQUE (race_distance_id, bib_number)
);

-- -----------------------------------------------------------------------------
-- 5. CHECKPOINTS
-- Split points / aid stations / finish line along a race distance
-- -----------------------------------------------------------------------------
CREATE TABLE checkpoints (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    race_distance_id   UUID NOT NULL REFERENCES race_distances(id) ON DELETE CASCADE,
    name               TEXT NOT NULL,
    distance_km        NUMERIC(6, 2) NOT NULL CHECK (distance_km >= 0),
    order_index        INTEGER NOT NULL CHECK (order_index > 0),
    UNIQUE (race_distance_id, order_index)
);

-- -----------------------------------------------------------------------------
-- 6. SPLIT EVENTS
-- Live checkpoint crossings (from timing providers or DIY volunteer timing app)
-- -----------------------------------------------------------------------------
CREATE TABLE split_events (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    result_id          UUID NOT NULL REFERENCES results(id) ON DELETE CASCADE,
    checkpoint_id      UUID NOT NULL REFERENCES checkpoints(id) ON DELETE CASCADE,
    recorded_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    elapsed_ms         BIGINT NOT NULL CHECK (elapsed_ms > 0),
    UNIQUE (result_id, checkpoint_id)
);

-- =============================================================================
-- INDEXES
-- =============================================================================
CREATE INDEX idx_races_status_date ON races (status, start_date DESC);
CREATE INDEX idx_races_city ON races (city);
CREATE INDEX idx_race_distances_race_id ON race_distances (race_id);
CREATE INDEX idx_runners_normalized_name ON runners (normalized_name);
CREATE INDEX idx_runners_club ON runners (club);
CREATE INDEX idx_results_distance_time ON results (race_distance_id, status, finish_time_ms ASC NULLS LAST);
CREATE INDEX idx_results_runner_id ON results (runner_id);
CREATE INDEX idx_split_events_result_id ON split_events (result_id);
CREATE INDEX idx_split_events_checkpoint_id ON split_events (checkpoint_id, elapsed_ms ASC);

-- =============================================================================
-- HELPER FUNCTION: Format milliseconds as HH:MM:SS (supports 24h+ ultras)
-- =============================================================================
CREATE OR REPLACE FUNCTION format_duration_ms(ms BIGINT)
RETURNS TEXT
LANGUAGE SQL
IMMUTABLE
AS $$
    SELECT CASE
        WHEN ms IS NULL THEN NULL
        ELSE LPAD((ms / 3600000)::TEXT, 2, '0')
             || ':' || LPAD(((ms % 3600000) / 60000)::TEXT, 2, '0')
             || ':' || LPAD(((ms % 60000) / 1000)::TEXT, 2, '0')
    END;
$$;

-- =============================================================================
-- HELPER FUNCTION: Format average pace as M:SS /km
-- =============================================================================
CREATE OR REPLACE FUNCTION format_pace_per_km(ms BIGINT, distance_km NUMERIC)
RETURNS TEXT
LANGUAGE SQL
IMMUTABLE
AS $$
    SELECT CASE
        WHEN ms IS NULL OR distance_km IS NULL OR distance_km <= 0 THEN NULL
        ELSE (ROUND((ms / 1000.0) / distance_km)::INTEGER / 60)::TEXT
             || ':'
             || LPAD((ROUND((ms / 1000.0) / distance_km)::INTEGER % 60)::TEXT, 2, '0')
    END;
$$;

-- =============================================================================
-- VIEW 1: Official / Final Race Leaderboard with Window Function Rankings
-- =============================================================================
CREATE OR REPLACE VIEW v_race_leaderboard AS
SELECT
    ra.id AS race_id,
    ra.slug AS race_slug,
    ra.name AS race_name,
    ra.start_date,
    rd.id AS race_distance_id,
    rd.label AS distance_label,
    rd.distance_km,
    res.id AS result_id,
    res.bib_number,
    res.status,
    res.category,
    run.id AS runner_id,
    run.slug AS runner_slug,
    CASE WHEN run.is_hidden THEN 'Hidden Runner' ELSE run.full_name END AS runner_name,
    run.gender,
    CASE WHEN run.is_hidden THEN NULL ELSE run.club END AS club,
    res.finish_time_ms,
    format_duration_ms(res.finish_time_ms) AS finish_time_formatted,
    format_pace_per_km(res.finish_time_ms, rd.distance_km) AS pace_per_km,
    CASE
        WHEN res.status = 'finished' AND res.finish_time_ms IS NOT NULL THEN
            RANK() OVER (
                PARTITION BY res.race_distance_id
                ORDER BY
                    CASE WHEN res.status = 'finished' AND res.finish_time_ms IS NOT NULL THEN 0 ELSE 1 END,
                    res.finish_time_ms ASC NULLS LAST
            )
    END AS overall_rank,
    CASE
        WHEN res.status = 'finished' AND res.finish_time_ms IS NOT NULL THEN
            RANK() OVER (
                PARTITION BY res.race_distance_id, run.gender
                ORDER BY
                    CASE WHEN res.status = 'finished' AND res.finish_time_ms IS NOT NULL THEN 0 ELSE 1 END,
                    res.finish_time_ms ASC NULLS LAST
            )
    END AS gender_rank,
    CASE
        WHEN res.status = 'finished' AND res.finish_time_ms IS NOT NULL AND res.category IS NOT NULL THEN
            RANK() OVER (
                PARTITION BY res.race_distance_id, res.category
                ORDER BY
                    CASE WHEN res.status = 'finished' AND res.finish_time_ms IS NOT NULL THEN 0 ELSE 1 END,
                    res.finish_time_ms ASC NULLS LAST
            )
    END AS category_rank
FROM results res
JOIN race_distances rd ON rd.id = res.race_distance_id
JOIN races ra ON ra.id = rd.race_id
JOIN runners run ON run.id = res.runner_id;

-- =============================================================================
-- VIEW 2: Live Standings (based on farthest checkpoint reached + fastest split)
-- =============================================================================
CREATE OR REPLACE VIEW v_live_standings AS
WITH latest_splits AS (
    SELECT DISTINCT ON (se.result_id)
        se.result_id,
        cp.id AS checkpoint_id,
        cp.name AS last_checkpoint_name,
        cp.distance_km AS last_checkpoint_km,
        cp.order_index AS last_checkpoint_order,
        se.elapsed_ms,
        se.recorded_at
    FROM split_events se
    JOIN checkpoints cp ON cp.id = se.checkpoint_id
    ORDER BY se.result_id, cp.order_index DESC, se.elapsed_ms ASC
)
SELECT
    ra.slug AS race_slug,
    ra.name AS race_name,
    rd.id AS race_distance_id,
    rd.label AS distance_label,
    res.bib_number,
    res.status,
    CASE WHEN run.is_hidden THEN 'Hidden Runner' ELSE run.full_name END AS runner_name,
    run.gender,
    run.club,
    ls.last_checkpoint_name,
    ls.last_checkpoint_km,
    ls.elapsed_ms,
    format_duration_ms(ls.elapsed_ms) AS elapsed_formatted,
    format_pace_per_km(ls.elapsed_ms, ls.last_checkpoint_km) AS current_pace_per_km,
    ls.recorded_at,
    RANK() OVER (
        PARTITION BY res.race_distance_id
        ORDER BY ls.last_checkpoint_order DESC, ls.elapsed_ms ASC
    ) AS live_rank
FROM latest_splits ls
JOIN results res ON res.id = ls.result_id
JOIN race_distances rd ON rd.id = res.race_distance_id
JOIN races ra ON ra.id = rd.race_id
JOIN runners run ON run.id = res.runner_id
WHERE res.status IN ('running', 'finished');

-- =============================================================================
-- VIEW 3: Runner Personal Bests (PBs) per Distance
-- =============================================================================
CREATE OR REPLACE VIEW v_runner_pbs AS
SELECT DISTINCT ON (res.runner_id, rd.distance_km)
    run.id AS runner_id,
    run.slug AS runner_slug,
    run.full_name,
    rd.distance_km,
    rd.label AS distance_label,
    res.finish_time_ms AS pb_time_ms,
    format_duration_ms(res.finish_time_ms) AS pb_formatted,
    format_pace_per_km(res.finish_time_ms, rd.distance_km) AS pb_pace_per_km,
    ra.name AS race_name,
    ra.start_date AS achieved_on
FROM results res
JOIN race_distances rd ON rd.id = res.race_distance_id
JOIN races ra ON ra.id = rd.race_id
JOIN runners run ON run.id = res.runner_id
WHERE res.status = 'finished'
  AND res.finish_time_ms IS NOT NULL
  AND run.is_hidden = FALSE
ORDER BY res.runner_id, rd.distance_km, res.finish_time_ms ASC;
