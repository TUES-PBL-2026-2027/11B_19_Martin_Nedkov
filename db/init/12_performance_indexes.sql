-- =============================================================================
-- RunHub (RunScore BG) - Migration 12: High-Speed Search & Profile Indexes
-- 1. pg_trgm GIN trigram indexes for sub-10ms Cyrillic/Latin ILIKE search
-- 2. Materialized runners.races_count maintained by an AFTER trigger on results
--    (eliminates expensive LEFT JOIN + GROUP BY across 30,000+ rows per search)
-- 100% idempotent.
-- =============================================================================

-- 1. Enable trigram extension for instant substring ILIKE queries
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

-- 2. Add denormalized finished races counter on runners + composite directory sort index
ALTER TABLE runners
    ADD COLUMN IF NOT EXISTS races_count INTEGER NOT NULL DEFAULT 0;

UPDATE runners r
SET races_count = COALESCE(sub.cnt, 0)
FROM (
    SELECT runner_id, COUNT(*) FILTER (WHERE status = 'finished')::INTEGER AS cnt
    FROM results
    GROUP BY runner_id
) sub
WHERE r.id = sub.runner_id
  AND r.races_count IS DISTINCT FROM COALESCE(sub.cnt, 0);

CREATE INDEX IF NOT EXISTS idx_runners_directory_fast
    ON runners (is_hidden, races_count DESC, full_name ASC);

-- 3. Trigger function to keep runners.races_count in sync automatically on INSERT/UPDATE/DELETE
CREATE OR REPLACE FUNCTION refresh_runner_races_count()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.status = 'finished' THEN
            UPDATE runners SET races_count = races_count + 1 WHERE id = NEW.runner_id;
        END IF;
        RETURN NEW;
    ELSIF TG_OP = 'DELETE' THEN
        IF OLD.status = 'finished' THEN
            UPDATE runners SET races_count = GREATEST(0, races_count - 1) WHERE id = OLD.runner_id;
        END IF;
        RETURN OLD;
    ELSIF TG_OP = 'UPDATE' THEN
        IF OLD.runner_id IS DISTINCT FROM NEW.runner_id THEN
            IF OLD.status = 'finished' THEN
                UPDATE runners SET races_count = GREATEST(0, races_count - 1) WHERE id = OLD.runner_id;
            END IF;
            IF NEW.status = 'finished' THEN
                UPDATE runners SET races_count = races_count + 1 WHERE id = NEW.runner_id;
            END IF;
        ELSIF OLD.status IS DISTINCT FROM NEW.status THEN
            IF OLD.status = 'finished' AND NEW.status <> 'finished' THEN
                UPDATE runners SET races_count = GREATEST(0, races_count - 1) WHERE id = NEW.runner_id;
            ELSIF OLD.status <> 'finished' AND NEW.status = 'finished' THEN
                UPDATE runners SET races_count = races_count + 1 WHERE id = NEW.runner_id;
            END IF;
        END IF;
        RETURN NEW;
    END IF;
    RETURN NULL;
END;
$$;

DROP TRIGGER IF EXISTS trg_results_sync_runner_races_count ON results;

CREATE TRIGGER trg_results_sync_runner_races_count
AFTER INSERT OR UPDATE OF status, runner_id OR DELETE ON results
FOR EACH ROW
EXECUTE FUNCTION refresh_runner_races_count();
