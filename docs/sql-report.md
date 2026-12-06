# PostgreSQL Database Design & SQL Report

This document summarizes the relational database architecture, normalization, integrity constraints, indexing strategy, and advanced PostgreSQL queries used in **RunScore BG**.

---

## 1. Normalization (1NF → 2NF → 3NF)

All **14 tables** across `db/init/01_schema.sql`, `03_automation.sql`, `04_profiles_and_prs.sql`, `05_auth.sql`, `08_race_series_and_surfaces.sql`, `09_claims_and_runner_hub.sql`, `15_email_verification_and_password_reset.sql`, and `29_gdpr_privacy_protection.sql` satisfy Third Normal Form (3NF):

1. **First Normal Form (1NF):**
   - Every column holds an atomic value (durations are stored as integer milliseconds `finish_time_ms` / `elapsed_ms`, not comma-separated or unparsed strings).
   - Multi-year recurring events are normalized via `race_series` (1) → `races` (N), and multi-distance events (*Sofia Marathon* having `10 km`, `21.1 km`, `42.2 km`) are decomposed into `races` (1) → `race_distances` (N) instead of repeating distance columns.
2. **Second Normal Form (2NF):**
   - All tables use surrogate `UUID` primary keys (`gen_random_uuid()`), and every non-key attribute depends on the full key. Composite candidate keys are enforced with `UNIQUE` constraints (`(race_id, label)`, `(race_distance_id, runner_id)`, `(result_id, checkpoint_id)`).
3. **Third Normal Form (3NF):**
   - Derived values such as formatted durations (`01:19:12`), average pace (`3:45 /km`), and rankings (`overall_rank`, `gender_rank`, `category_rank`) are **never redundantly stored** in `results`—they are computed dynamically via immutable SQL functions and views (`v_race_leaderboard`, `v_live_standings`, `v_runner_pbs`) so updates never go stale.
   - Authentication credentials live in `users`, separated from athlete identity in `runners` via nullable `runners.user_id`.

---

## 2. Integrity Constraints

| Table | Primary & Foreign Keys | Domain (`CHECK`) & Uniqueness Constraints |
|---|---|---|
| `race_series` | `PK (id)` | `slug` `UNIQUE`; `surface IN ('road', 'trail', 'track', 'cross_country')` |
| `races` | `PK (id)`, `FK series_id → race_series(id) ON DELETE SET NULL` | `slug` `UNIQUE`; `surface IN ('road', 'trail', 'track', 'cross_country')`; `status IN ('upcoming', 'live', 'completed', 'cancelled')`; `edition_year BETWEEN 1950 AND 2100` |
| `race_distances` | `PK (id)`, `FK race_id → races(id) ON DELETE CASCADE` | `distance_km > 0`; `elevation_gain_m >= 0`; `ranking_mode IN ('time', 'distance')`; `duration_minutes IS NULL OR duration_minutes > 0`; `UNIQUE (race_id, label)` |
| `users` | `PK (id)` | `email` `UNIQUE`; `role IN ('runner', 'organizer', 'admin')`; `email_verified BOOLEAN` |
| `auth_tokens` | `PK (id)`, `FK user_id → users(id) ON DELETE CASCADE` | `token_type IN ('email_verify', 'password_reset')`; stores SHA-256 `code_hash` with `expires_at` and single-use `used_at` |
| `runners` | `PK (id)`, `FK user_id → users(id) ON DELETE SET NULL` | `slug` `UNIQUE`; `user_id` `UNIQUE`; `strava_athlete_id` `UNIQUE`; `gender IN ('M', 'F', 'Other')`; `birth_year BETWEEN 1920 AND 2025` |
| `results` | `PK (id)`, `FK race_distance_id → race_distances(id) ON DELETE CASCADE`, `FK runner_id → runners(id) ON DELETE RESTRICT` | `status IN ('registered', 'running', 'finished', 'dnf', 'dns', 'dsq')`; `finish_time_ms IS NULL OR finish_time_ms > 0`; `distance_achieved_km >= 0`; `laps_completed >= 0`; `UNIQUE (race_distance_id, runner_id)`; `UNIQUE (race_distance_id, bib_number)` |
| `checkpoints` | `PK (id)`, `FK race_distance_id → race_distances(id) ON DELETE CASCADE` | `distance_km >= 0`; `order_index > 0`; `UNIQUE (race_distance_id, order_index)` |
| `split_events` | `PK (id)`, `FK result_id → results(id) ON DELETE CASCADE`, `FK checkpoint_id → checkpoints(id) ON DELETE CASCADE` | `elapsed_ms > 0`; `UNIQUE (result_id, checkpoint_id)` |
| `personal_records` | `PK (id)`, `FK runner_id → runners(id) ON DELETE CASCADE` | `distance_km > 0`; `time_ms > 0`; `verification_source IN ('official_race', 'strava', 'self_reported')`; `UNIQUE (runner_id, verification_source, external_activity_id)` |
| `sync_sources` | `PK (id)`, `FK race_distance_id → race_distances(id) ON DELETE CASCADE` | `poll_interval_seconds >= 5`; `UNIQUE (race_distance_id, provider_key)` |
| `sync_runs` | `PK (id)`, `FK sync_source_id → sync_sources(id) ON DELETE CASCADE` | `trigger_type IN ('scheduled', 'manual')`; `status IN ('success', 'failed', 'skipped')` |
| `claim_requests` | `PK (id)`, `FK runner_id → runners(id) ON DELETE CASCADE`, `FK user_id → users(id) ON DELETE CASCADE`, `FK reviewed_by → users(id) ON DELETE SET NULL` | `method IN ('gpx_upload', 'bib_verify', 'manual_review')`; `status IN ('pending', 'approved', 'rejected')`; partial `UNIQUE (runner_id, user_id) WHERE status = 'pending'` |
| `privacy_removal_requests` | `PK (id)`, `FK runner_id → runners(id) ON DELETE CASCADE`, `FK reviewed_by → users(id) ON DELETE SET NULL` | `status IN ('pending', 'approved', 'rejected')`; partial `UNIQUE (runner_id, LOWER(requester_email)) WHERE status = 'pending'` |

### Relational Key & Cardinality Map

- **1 : 1 (Optional Ownership):** `users (1) ↔ (0..1) runners` via `UNIQUE FK runners.user_id` — unifies race timing imports (`runners`) with optional claimed accounts (`users`).
- **1 : N (Parent → Children):** `race_series → races`, `races → race_distances`, `race_distances → checkpoints`, `race_distances → sync_sources`, `sync_sources → sync_runs`, `runners → personal_records`, `runners → privacy_removal_requests`.
- **N : M (Junction Tables with Attributes):**
  - `race_distances ↔ runners` resolved through `results` (`UNIQUE (race_distance_id, runner_id)` + `bib_number`, `status`, `finish_time_ms`, `category`).
  - `results ↔ checkpoints` resolved through `split_events` (`UNIQUE (result_id, checkpoint_id)` + `elapsed_ms`, `recorded_at`).
- **Purposeful Referential Actions:**
  - `ON DELETE CASCADE`: Deleting an event/distance removes its child distances, checkpoints, splits, and sync logs automatically.
  - `ON DELETE RESTRICT`: Prevents deleting a `runners` profile if official race `results` still reference it (preserves historical race integrity; GDPR uses soft-hiding via `is_hidden`).
  - `ON DELETE SET NULL`: Deleting a user account (`users`) unclaims their athlete profile (`runners.user_id = NULL`) without erasing their public race history.

---

## 3. Indexing Strategy

**100% of Foreign Keys** across all 14 tables are covered by B-Tree indexes (either via dedicated FK indexes or leading composite key columns), alongside **partial** and **functional unique** indexes in `db/init/06_index_optimizations.sql`, `08_race_series_and_surfaces.sql`, `09_claims_and_runner_hub.sql`, `15_email_verification_and_password_reset.sql`, and `29_gdpr_privacy_protection.sql`:

| Index Name | Table & Columns / Expression | Query Pattern Accelerated |
|---|---|---|
| `idx_race_series_surface_city` | `race_series (surface, city)` | Filtering recurring Bulgarian race series by surface and city |
| `idx_races_series_year` | `races (series_id, start_date DESC)` | Loading all historical editions (`2026`, `2025`, `2024`) & course records for a race series (FK index) |
| `idx_races_status_date` | `races (status, start_date DESC)` | Race calendar filtering by `live` / `upcoming` / `completed` ordered chronologically |
| `idx_races_surface_date` | `races (surface, start_date DESC)` | Filtering Race Center by `road` / `trail` / `track` ordered chronologically |
| `idx_races_city` | `races (city)` | City filter lookups (`Sofia`, `Plovdiv`, `Varna`) |
| `idx_race_distances_race_id` | `race_distances (race_id)` | Joining race distances to parent events (FK index) |
| `idx_runners_normalized_name` | `runners (normalized_name)` | Fast Cyrillic/Latin athlete deduplication during imports & directory search |
| `idx_runners_club` | `runners (club)` | Filtering and aggregating club stats |
| `idx_runners_user_id` | `runners (user_id)` | Claimed athlete lookup on login & `/api/auth/me` (FK index) |
| `idx_users_email_lower_unique` | `UNIQUE ON users (LOWER(email))` | Functional unique index: fast case-insensitive login + DB-enforced uniqueness |
| `idx_results_distance_time` | `results (race_distance_id, status, finish_time_ms ASC NULLS LAST)` | Pre-sorted leaderboard rendering & window rank computation (FK index) |
| `idx_results_finished_partial` | `results (race_distance_id, finish_time_ms ASC) WHERE status = 'finished' AND finish_time_ms IS NOT NULL` | **Partial B-Tree index** excluding DNF/DNS/registered rows for compact finisher scans |
| `idx_results_runner_id` | `results (runner_id)` | Athlete race history & Personal Bests aggregation (`v_runner_pbs`, FK index) |
| `idx_split_events_result_id` | `split_events (result_id)` | Fetching latest checkpoint per runner in `v_live_standings` (FK index) |
| `idx_split_events_checkpoint_id` | `split_events (checkpoint_id, elapsed_ms ASC)` | Checkpoint split ordering (FK index) |
| `idx_personal_records_runner` | `personal_records (runner_id, distance_km)` | Fetching Strava & self-reported PRs on athlete profiles (FK index) |
| `idx_sync_sources_enabled` | `sync_sources (enabled, last_synced_at)` | Scheduler lookup for due automated feeds (`findDueEnabledSources`) |
| `idx_sync_runs_started_at` | `sync_runs (started_at DESC)` | Audit log timeline in Organizer Studio |
| `idx_sync_runs_source_started` | `sync_runs (sync_source_id, started_at DESC)` | Per-source sync history & FK coverage on `sync_runs.sync_source_id` |
| `idx_runners_norm_gender_birth` | `runners (normalized_name, gender, birth_year)` | Disambiguated athlete matching during imports (separating same-name runners) |
| `idx_claim_requests_status_created` | `claim_requests (status, created_at DESC)` | Admin pending profile-claim approval queue |
| `idx_claim_requests_runner_id` / `user_id` / `reviewed_by` | `claim_requests` FK indexes + partial unique `(runner_id, user_id) WHERE status = 'pending'` | Full FK coverage & single-pending-claim enforcement |
| `idx_privacy_removal_status_created` / `runner_id` / `reviewed_by` / `one_pending` | `privacy_removal_requests` queue/FK indexes + partial unique `(runner_id, LOWER(requester_email)) WHERE status = 'pending'` | Admin GDPR opt-out queue, 100% FK coverage & duplicate pending-request guard |
| `idx_runners_*_trgm` & `idx_races_name_trgm` | `GIN (... gin_trgm_ops)` (`pg_trgm` extension) | Sub-10ms substring `ILIKE '%query%'` search across Cyrillic & Latin runner/club/race names |
| `idx_runners_directory_fast` | `runners (is_hidden, races_count DESC, full_name ASC)` | Instant paginated Runners Hub sorting using trigger-maintained `runners.races_count` (`trg_results_sync_runner_races_count`) |
| `idx_auth_tokens_user_type` & `idx_auth_tokens_active_hash` | `auth_tokens (user_id, token_type, created_at DESC)` + partial `(code_hash) WHERE used_at IS NULL` | FK index on `auth_tokens.user_id`, 60s resend cooldown checks, and fast single-use SHA-256 code lookup |
| `idx_results_distance_achieved` | `results (race_distance_id, distance_achieved_km DESC NULLS LAST, laps_completed DESC NULLS LAST, finish_time_ms ASC NULLS LAST) WHERE distance_achieved_km IS NOT NULL` | Partial B-Tree index for 6h/12h/24h timed runs and Backyard Ultra leaderboards ranked by distance & laps covered |

---

## 4. Advanced PostgreSQL Features Used

1. **Window Functions (`RANK() OVER`):**
   - `v_race_leaderboard` computes `overall_rank`, `gender_rank`, and `category_rank` in one pass with `PARTITION BY` over `race_distance_id`, `(race_distance_id, gender)`, and `(race_distance_id, category)`.
   - `v_live_standings` ranks active runners by farthest checkpoint reached (`last_checkpoint_order DESC`) and fastest split (`elapsed_ms ASC`).
2. **PostgreSQL `DISTINCT ON`:**
   - `v_live_standings` uses `DISTINCT ON (se.result_id)` inside a CTE (`latest_splits`) to pick each active runner's farthest checkpoint.
   - `v_runner_pbs` uses `DISTINCT ON (res.runner_id, rd.distance_km)` ordered by `res.finish_time_ms ASC` to extract each runner's fastest official time per distance.
3. **Immutable SQL Functions:**
   - `format_duration_ms(BIGINT)` and `format_pace_per_km(BIGINT, NUMERIC)` are marked `IMMUTABLE`, enabling the planner to evaluate formatting consistently inside views and queries.
4. **Idempotent Upserts (`ON CONFLICT ... DO UPDATE`):**
   - Used across `results`, `split_events`, `races`, `race_distances`, `personal_records`, and `sync_sources` so repeated automated syncs never create duplicate rows.
5. **Conditional Aggregates (`FILTER (WHERE ...)`):**
   - Demonstrated in `db/queries/examples.sql` for computing per-club finisher counts and total distance raced.
6. **Time Interval Arithmetic (`make_interval`):**
   - `PostgresSyncRepository.findDueEnabledSources()` uses `last_synced_at + make_interval(secs => poll_interval_seconds) <= NOW()` directly in SQL.

---

## 5. Running `EXPLAIN (ANALYZE, BUFFERS)` Live

Start PostgreSQL via Docker and pipe [explain_analyze.sql](file:///c:/Workspace/Career/runscore-bg/db/queries/explain_analyze.sql) into `psql` to inspect real execution plans, index scans, and buffer hits on the populated dataset:

```powershell
docker compose up -d postgres
Get-Content db/queries/explain_analyze.sql | docker exec -i runscore_bg_postgres psql -U runscore -d runscore_bg
```
