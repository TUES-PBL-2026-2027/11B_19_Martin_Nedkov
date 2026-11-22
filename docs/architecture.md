# Architecture, OOP Principles & Database Design

## System Architecture

```text
React + TypeScript (Vite, :5173)
        │  REST JSON (/api/*)
        ▼
Java 21 + Spring Boot 3 Backend (:8085)
  ├── Controller Layer   (RaceController, RunnerController, TimingController)
  ├── Service Layer      (RaceService, RunnerService, TimingService)
  ├── Domain Layer       (Race hierarchy, RaceTime VO, RankingStrategy, TimingImporter)
  └── Repository Layer   (RaceRepository, RunnerRepository, ResultRepository -> JDBC SQL)
        │  JDBC (raw SQL + PostgreSQL Views)
        ▼
PostgreSQL 16 (Docker :5433 or Local, configurable via SPRING_DATASOURCE_URL)
```

---

## OOP Principles Demonstrated in `backend/`

| OOP Principle | Where It Lives in Code | What It Does |
|---|---|---|
| **Encapsulation** | `domain/model/RaceTime.java`, `Runner.java`, `RaceDistance.java` | Private immutable fields, invariant checks in constructors/factories (e.g., positive durations, valid clock ranges), and GDPR masking via `Runner.getDisplayName()`. |
| **Abstraction** | `domain/model/Race.java`, `domain/importer/TimingImporter.java`, `domain/ranking/RankingStrategy.java`, `repository/*Repository.java` | Abstract base class and clean interfaces hiding implementation details from services and controllers. |
| **Inheritance** | `RoadRace`, `TrailRace`, `TrackRace` extending `Race` | Shared event attributes & behavior live in `Race`; surface-specific logic lives in subclasses. |
| **Polymorphism** | `Race.create(...)` + overridden `calculateDifficultyIndex(RaceDistance)` & `getSurfaceBadge()` | `RaceService` treats all races polymorphically as `Race`; `TrailRace` applies ITRA-inspired elevation weighting (`100m ≈ 1km × 1.15`), while `RoadRace` and `TrackRace` use their own formulas. |
| **Strategy Pattern (Open/Closed)** | `TimingImporter` (`CsvTimingImporter`), `TimingFeedProvider` (`HttpCsvFeedProvider`, `FiveKmRunFeedProvider`, `DemoLiveSimulationProvider`), `RaceDiscoverySource` (`FiveKmRunDiscoverySource`, `TracksportCalendarDiscoverySource`), & `RankingStrategy` | Adding a new Bulgarian timing provider or race calendar source requires adding one new class without modifying `TimingService`, `SyncOrchestratorService`, or `RaceDiscoveryService`. |
| **Dependency Inversion** | `RaceService` / `RunnerService` / `TimingService` depend on repository & importer interfaces | Controllers and services never depend directly on JDBC implementation details. |

---

## Entity-Relationship Diagram (PostgreSQL)

```mermaid
erDiagram
    RACES ||--o{ RACE_DISTANCES : "has distances"
    RACE_DISTANCES ||--o{ RESULTS : "has entries"
    RUNNERS ||--o{ RESULTS : "participates in"
    RACE_DISTANCES ||--o{ CHECKPOINTS : "has checkpoints"
    RESULTS ||--o{ SPLIT_EVENTS : "records splits"
    CHECKPOINTS ||--o{ SPLIT_EVENTS : "logged at"

    RACES {
        uuid id PK
        text slug UK
        text name
        text city
        timestamptz start_date
        text surface
        text status
    }

    RACE_DISTANCES {
        uuid id PK
        uuid race_id FK
        text label
        numeric distance_km
        int elevation_gain_m
    }

    RUNNERS {
        uuid id PK
        text slug UK
        text full_name
        text normalized_name
        text gender
        int birth_year
        text club
        boolean is_hidden
    }

    RESULTS {
        uuid id PK
        uuid race_distance_id FK
        uuid runner_id FK
        text bib_number
        text status
        bigint finish_time_ms
        text category
    }

    CHECKPOINTS {
        uuid id PK
        uuid race_distance_id FK
        text name
        numeric distance_km
        int order_index
    }

    SPLIT_EVENTS {
        uuid id PK
        uuid result_id FK
        uuid checkpoint_id FK
        timestamptz recorded_at
        bigint elapsed_ms
    }
```

---

## REST API Endpoints

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/races?status=&surface=&q=` | List races with polymorphic difficulty index & distances |
| `GET` | `/api/races/{slug}` | Race detail, distances, and live checkpoints |
| `POST` | `/api/races` | Create a new race + distances + default finish checkpoint |
| `GET` | `/api/races/{slug}/leaderboard?distanceId=&gender=&q=` | Official leaderboard from PostgreSQL `v_race_leaderboard` view |
| `GET` | `/api/races/{slug}/live?distanceId=` | Live standings from PostgreSQL `v_live_standings` view |
| `GET` | `/api/runners?q=` | Search runners (supports Cyrillic and Latin via transliteration) |
| `GET` | `/api/runners/{slug}` | Runner profile, Personal Bests (`v_runner_pbs`), and race history |
| `PATCH` | `/api/runners/{slug}/privacy` | Toggle GDPR `is_hidden` flag |
| `POST` | `/api/timing/races/{slug}/import-csv` | Bulk import CSV results via `TimingImporter` strategy |
| `POST` | `/api/timing/races/{slug}/splits` | Record a volunteer live checkpoint split and return updated live standings |
| `GET` | `/api/sync/providers` | List registered automated `TimingFeedProvider` adapters |
| `GET` | `/api/sync/sources` | List configured automated feed sources (`sync_sources`) |
| `POST` | `/api/sync/sources` | Connect an automated feed provider (e.g., remote HTTP CSV) to a race distance |
| `PATCH` | `/api/sync/sources/{id}/toggle` | Enable/disable scheduled `@Scheduled` polling for a source |
| `POST` | `/api/sync/sources/{id}/run` | Trigger an immediate manual sync and log audit entry in `sync_runs` |
| `GET` | `/api/sync/runs` | View recent automated & manual sync audit logs |
| `POST` | `/api/sync/discover` | Auto-discover Bulgarian races (`5kmrun.bg`, `XLkmrun`, `Tracksport.Live`) & sync official results |
| `GET` | `/api/strava/status` | Check whether Strava OAuth2 credentials are configured |
| `GET` | `/api/strava/connect/{slug}` | Start Strava OAuth2 flow to verify GPS-recorded PRs |
| `POST` | `/api/strava/sync/{slug}` | Sync GPS-verified running PRs from a connected Strava account |
