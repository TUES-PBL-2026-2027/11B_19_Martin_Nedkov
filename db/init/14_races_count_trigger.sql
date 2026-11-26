-- =============================================================================
-- RunHub (RunScore BG) - Migration 14: Trigger to Keep runners.races_count Live
-- Automatically increments/decrements runners.races_count on results changes.
-- 100% idempotent.
-- =============================================================================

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
                UPDATE runners SET races_count = GREATEST(0, races_count - 1) WHERE id = OLD.runner_id;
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
