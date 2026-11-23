# Architecture, OOP Principles & Database Design

## System Architecture

```text
Browser / Mobile PWA
        │
        ▼
React 19 + TypeScript (Nginx :3000 in Docker / Vite :5173 in Dev)
        │  REST JSON (/api/* + Bearer JWT)
        ▼
Java 21 + Spring Boot 3 Backend (:8085)
  ├── Controller Layer   (AuthController, RaceController, RunnerController, TimingController, SyncController, StravaController)
  ├── Service Layer      (AuthService, RaceService, RunnerService, TimingService, SyncOrchestratorService, RaceDiscoveryService, StravaService)
  ├── Scheduler          (RaceSyncScheduler -> @Scheduled live polling & nightly 03:00 BG race discovery)
  ├── Domain Layer       (Race hierarchy, RaceTime VO, RankingStrategy, TimingImporter, TimingFeedProvider, RaceDiscoverySource, Auth)
  └── Repository Layer   (RaceRepository, RunnerRepository, ResultRepository, SyncRepository, UserRepository -> JDBC SQL)
        │  JDBC (raw SQL + PostgreSQL Views)
        ▼
PostgreSQL 16 (Docker :5433 or Internal Docker Network :5432)
```

---

## OOP Principles Demonstrated in `backend/`

| OOP Principle | Where It Lives in Code | What It Does |
|---|---|---|
| **Encapsulation** | `domain/model/RaceTime.java`, `Runner.java`, `RaceDistance.java`, `domain/auth/PasswordHasher.java` | Private immutable fields, invariant checks in constructors/factories (positive durations, valid clock ranges), PBKDF2 salt encapsulation, and GDPR masking via `Runner.getDisplayName()` + ownership checks via `Runner.isOwnedBy()`. |
| **Abstraction** | `domain/model/Race.java`, `TimingImporter.java`, `TimingFeedProvider.java`, `RaceDiscoverySource.java`, `RankingStrategy.java`, `repository/*Repository.java` | Abstract base class and narrow interfaces hiding database, HTTP scraping, and ranking implementation details from services and controllers. |
| **Inheritance** | `RoadRace`, `TrailRace`, `TrackRace` extending `Race` | Shared event metadata & invariants live in `Race`; surface-specific effort formulas live in concrete subclasses. |
| **Polymorphism** | `Race.create(...)` + overridden `calculateDifficultyIndex(RaceDistance)` & `getSurfaceBadge()` | `RaceService` treats all events uniformly as `Race`; `TrailRace` applies elevation effort weighting (`100m ≈ 1km × 1.15`), while `RoadRace` and `TrackRace` use their own formulas. |
| **Strategy & Adapter Patterns (Open/Closed)** | `TimingImporter` (`CsvTimingImporter`), `TimingFeedProvider` (`FiveKmRunFeedProvider`, `HttpCsvFeedProvider`, `DemoLiveSimulationProvider`), `RaceDiscoverySource` (`FiveKmRunDiscoverySource`, `TracksportCalendarDiscoverySource`), `RankingStrategy` | Adding a new Bulgarian timing provider or race calendar source requires adding one new `@Component` class without modifying `TimingService`, `SyncOrchestratorService`, or `RaceDiscoveryService`. |
| **Dependency Inversion** | Services inject `Repository`, `TimingImporter`, `TimingFeedProvider`, and `RaceDiscoverySource` interfaces | Business logic never depends directly on `JdbcClient` or concrete HTTP adapters. |

---

## UML Class Diagram (Backend OOP Core)

```mermaid
classDiagram
    class Race {
        <<abstract>>
        -UUID id
        -String slug
        -String name
        -RaceStatus status
        -List~RaceDistance~ distances
        +create(...) Race$
        +getSurface()* RaceSurface
        +getSurfaceBadge()* String
        +calculateDifficultyIndex(RaceDistance)* int
        +calculateMaxDifficultyIndex() int
    }

    class RoadRace {
        +getSurface() RaceSurface
        +getSurfaceBadge() String
        +calculateDifficultyIndex(RaceDistance) int
    }

    class TrailRace {
        +getSurface() RaceSurface
        +getSurfaceBadge() String
        +calculateDifficultyIndex(RaceDistance) int
    }

    class TrackRace {
        +getSurface() RaceSurface
        +getSurfaceBadge() String
        +calculateDifficultyIndex(RaceDistance) int
    }

    class RaceDistance {
        -UUID id
        -String label
        -BigDecimal distanceKm
        -int elevationGainM
    }

    class Runner {
        -UUID id
        -String fullName
        -String normalizedName
        -boolean hidden
        -UUID userId
        +getDisplayName() String
        +isClaimed() boolean
        +isOwnedBy(UUID) boolean
        +isStravaConnected() boolean
    }

    class RaceTime {
        <<value object>>
        -long milliseconds
        +ofMillis(long)$ RaceTime
        +parse(String)$ RaceTime
        +formatClock() String
        +formatPacePerKm(BigDecimal) String
    }

    class TimingFeedProvider {
        <<interface>>
        +getProviderKey() String
        +fetchUpdates(SyncContext) SyncPayload
    }

    class FiveKmRunFeedProvider {
        +parseEventHtml(String) List~ParsedResultRow~
    }

    class HttpCsvFeedProvider {
        +fetchUpdates(SyncContext) SyncPayload
    }

    class DemoLiveSimulationProvider {
        +fetchUpdates(SyncContext) SyncPayload
    }

    class RaceDiscoverySource {
        <<interface>>
        +getSourceKey() String
        +discoverRaces(int) List~DiscoveredRace~
    }

    class FiveKmRunDiscoverySource
    class TracksportCalendarDiscoverySource

    class RankingStrategy~T~ {
        <<interface>>
        +rank(List~T~) List~RankedItem~T~~
    }

    class StandardFinishRankingStrategy
    class LiveCheckpointRankingStrategy

    Race <|-- RoadRace
    Race <|-- TrailRace
    Race <|-- TrackRace
    Race *-- RaceDistance

    TimingFeedProvider <|.. FiveKmRunFeedProvider
    TimingFeedProvider <|.. HttpCsvFeedProvider
    TimingFeedProvider <|.. DemoLiveSimulationProvider

    RaceDiscoverySource <|.. FiveKmRunDiscoverySource
    RaceDiscoverySource <|.. TracksportCalendarDiscoverySource

    RankingStrategy <|.. StandardFinishRankingStrategy
    RankingStrategy <|.. LiveCheckpointRankingStrategy
```

---

## Entity-Relationship Diagram (PostgreSQL — 10 Tables)

```mermaid
erDiagram
    USERS ||--o| RUNNERS : "claims"
    RACES ||--o{ RACE_DISTANCES : "has distances"
    RACE_DISTANCES ||--o{ RESULTS : "has entries"
    RUNNERS ||--o{ RESULTS : "participates in"
    RUNNERS ||--o{ PERSONAL_RECORDS : "logs verified PRs"
    RACE_DISTANCES ||--o{ CHECKPOINTS : "has checkpoints"
    RESULTS ||--o{ SPLIT_EVENTS : "records splits"
    CHECKPOINTS ||--o{ SPLIT_EVENTS : "logged at"
    RACE_DISTANCES ||--o{ SYNC_SOURCES : "configured feed"
    SYNC_SOURCES ||--o{ SYNC_RUNS : "audit log"

    USERS {
        uuid id PK
        text email UK
        text password_hash
        text display_name
        text role
    }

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
        uuid user_id FK
        text slug UK
        text full_name
        text normalized_name
        text gender
        int birth_year
        text club
        boolean is_hidden
        bigint strava_athlete_id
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

    PERSONAL_RECORDS {
        uuid id PK
        uuid runner_id FK
        text distance_label
        numeric distance_km
        bigint time_ms
        text verification_source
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

    SYNC_SOURCES {
        uuid id PK
        uuid race_distance_id FK
        text provider_key
        text source_url
        boolean enabled
        int poll_interval_seconds
    }

    SYNC_RUNS {
        uuid id PK
        uuid sync_source_id FK
        text trigger_type
        text status
        int records_processed
        timestamptz started_at
    }
```

---

## REST API Endpoints

| Method | Endpoint | Auth | Description |
|---|---|---|---|
| `POST` | `/api/auth/register` | Public | Register a runner account and return a signed JWT |
| `POST` | `/api/auth/login` | Public | Authenticate with email/password and return JWT + claimed profile info |
| `GET` | `/api/auth/me` | Bearer JWT | Return current signed-in user and claimed runner slug |
| `GET` | `/api/races?status=&surface=&q=` | Public | List races with surface difficulty index & distances |
| `GET` | `/api/races/{slug}` | Public | Race detail, distances, and live checkpoints |
| `POST` | `/api/races` | Public | Create a new race + distances + default finish checkpoint |
| `GET` | `/api/races/{slug}/leaderboard` | Public | Official leaderboard from PostgreSQL `v_race_leaderboard` view |
| `GET` | `/api/races/{slug}/live` | Public | Live standings from PostgreSQL `v_live_standings` view |
| `GET` | `/api/runners?q=` | Public | Search runners (supports Cyrillic & Latin transliteration) |
| `POST` | `/api/runners` | Bearer JWT | Create and automatically claim a new athlete profile |
| `GET` | `/api/runners/{slug}` | Optional JWT | Runner profile, Personal Bests (`v_runner_pbs` + `personal_records`), race history & `ownedByCurrentUser` |
| `POST` | `/api/runners/{slug}/claim` | Bearer JWT | Atomically claim an unclaimed athlete profile |
| `PUT` | `/api/runners/{slug}` | Owner JWT | Update city, club, birth year, and bio (`403` if non-owner) |
| `POST` | `/api/runners/{slug}/prs` | Owner JWT | Add a `self_reported` PR (`401`/`403` enforced) |
| `DELETE` | `/api/runners/{slug}/prs/{recordId}` | Owner JWT | Delete a custom PR (`401`/`403` enforced) |
| `PATCH` | `/api/runners/{slug}/privacy` | Owner JWT | Toggle GDPR `is_hidden` flag (`401`/`403` enforced) |
| `POST` | `/api/timing/races/{slug}/import-csv` | Public (MVP) | Bulk import CSV results via `TimingImporter` strategy |
| `POST` | `/api/timing/races/{slug}/splits` | Public (MVP) | Record a volunteer live checkpoint split |
| `GET` | `/api/sync/providers` | Public | List registered automated `TimingFeedProvider` adapters |
| `GET` | `/api/sync/sources` | Public | List configured automated feed sources (`sync_sources`) |
| `POST` | `/api/sync/sources` | Public | Connect an automated feed provider to a race distance |
| `PATCH` | `/api/sync/sources/{id}/toggle` | Public | Enable/disable scheduled `@Scheduled` polling |
| `POST` | `/api/sync/sources/{id}/run` | Public | Trigger an immediate manual sync and log to `sync_runs` |
| `GET` | `/api/sync/runs` | Public | View recent automated & manual sync audit logs |
| `POST` | `/api/sync/discover` | Public | Auto-discover Bulgarian races (`5kmrun.bg`, `XLkmrun`, `Tracksport.Live`) & sync finishers |
| `GET` | `/api/strava/status` | Public | Check whether Strava OAuth2 credentials are configured |
| `GET` | `/api/strava/connect/{slug}` | Owner JWT | Start Strava OAuth2 flow for GPS-verified PRs |
| `POST` | `/api/strava/sync/{slug}` | Owner JWT | Sync GPS-recorded PRs from connected Strava account |
