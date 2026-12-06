# RunHub (RunScore BG) — Architecture, Requirements, SOLID OOP & API Specification

This document covers the complete **5-phase multi-subject architecture** of **RunHub (RunScore BG)** — Bulgaria's unified running calendar, official results aggregator, live checkpoint tracker, and verified athlete profile hub.

---

## 1. Five-Phase Curriculum Mapping (*Проекти: един проект, пет фази*)

| Phase | Subjects | Deliverables in Repository |
|---|---|---|
| **1. Plan** | **РС** (*Разработка на софтуер*) | Functional & Non-Functional Requirements (§2), UML Class Diagram (§5), 14-Table ER Diagram (§6), and REST API Specification (§7) in [architecture.md](file:///c:/Workspace/Career/runscore-bg/docs/architecture.md). |
| **2. Code** | **БД + ООП** | **БД:** 14-table 3NF PostgreSQL 16 schema, 100% FK index coverage, partial & `pg_trgm` GIN indexes, views, triggers, and immutable SQL functions ([sql-report.md](file:///c:/Workspace/Career/runscore-bg/docs/sql-report.md), `db/init/01–30`). **ООП:** Java 21 + Spring Boot 3 layered backend following all 5 **SOLID** principles (§4), raw Spring JDBC (no ORM magic). |
| **3. Build** | **ВОТ** (*Облачни технологии / DevOps*) | Multi-stage Dockerfiles (`backend/Dockerfile`, `frontend/Dockerfile`) and `docker-compose.yml` running PostgreSQL 16 + Spring Boot API + Nginx-served React PWA. |
| **4. Test** | **ООП + РС** | **78 JUnit 5 automated tests** across 23 test suites covering OOP polymorphism, SOLID/OCP extensibility, ranking strategies, CSV/PDF/JSON timing parsers, GPX claim verification, GDPR/privacy filtering, PBKDF2/JWT/email-code security, and pace sanity validation. |
| **5. Release** | **ВОТ** | **GitHub Actions CI** (`.github/workflows/ci.yml`: Java 21 JUnit + JAR build, PostgreSQL 16 migration + query verification, React + TypeScript build) and live cloud deployment on **Render** (Docker API + PostgreSQL) and **Vercel** (Frontend CDN). |

---

## 2. Requirements Specification (*Изисквания* — Phase 1: РС)

### Functional Requirements (FR)
- **FR-1 — Unified Bulgarian Race Calendar:** Aggregate upcoming, live, and completed running races across Bulgaria (Road, Trail, Track, Cross Country, plus Timed 6h/12h/24h & Backyard Ultras), filterable by status, surface, city, and search query, with automatic multi-year series grouping (`race_series`).
- **FR-2 — Official Leaderboards & Distance-Ranked Ultras:** Display per-distance official leaderboards with podiums, overall/gender/category rankings, gap to leader, average pace, and search/gender filters. Fixed-distance races rank by `finish_time_ms ASC`; timed/backyard ultras rank by `distance_achieved_km DESC, laps_completed DESC`.
- **FR-3 — Live Volunteer Checkpoint Timing:** Support real-time split recording at intermediate checkpoints and automatic live standings calculation (`v_live_standings`), auto-updating every 5 seconds.
- **FR-4 — Automated Multi-Platform Results Ingestion:** Automatically discover events and sync official finishers from Bulgarian timing platforms (`5kmrun.bg`, `Tracksport.Live`, `my.raceresult.com` / `RaceTimingBG`, `TrailSeries.bg`, `Race-Tracking.com`, `MYLAPS Sporthive`, `Kalendar Byagane`), plus manual organizer CSV/TSV and PDF protocol uploads with World-Record pace sanity gates.
- **FR-5 — Unified Runner Profiles & Claim Verification:** Deduplicate athletes across Cyrillic and Latin spellings (`BulgarianTransliterator`), show Best Recorded Times and 3-year race history, and allow athletes to claim profiles via `.GPX` watch verification, Strava OAuth, race bib/ID, or admin review, with GDPR hide/restore and result unlinking.
- **FR-6 — Account Security & Role-Based Access Control:** Email/password authentication with PBKDF2-HMAC-SHA256 hashing, HMAC-SHA256 JWT tokens, 6-digit SHA-256-hashed single-use email verification & password reset codes, and `runner` / `organizer` / `admin` authorization boundaries.

### Non-Functional Requirements (NFR)
- **NFR-1 — Extensibility (Open/Closed Principle):** Adding a new timing feed provider, race discovery source, file import format, or ranking mode must require **zero modifications** to existing orchestration services.
- **NFR-2 — Data Integrity & Performance:** Enforce relational 3NF invariants in PostgreSQL (`CHECK`, `UNIQUE`, `FK` constraints), 100% FK index coverage, and sub-50 ms paginated search across 15,000+ runners via `pg_trgm` GIN indexes and trigger-maintained `races_count`.
- **NFR-3 — Mobile-First Usability & Security:** Zero horizontal overflow on mobile viewports, zero raw stack traces leaked by `GlobalExceptionHandler`, parameterized JDBC queries preventing SQL injection, and XXE-hardened GPX XML parsing.

---

## 3. System Architecture

```text
Browser / Mobile PWA (Vercel CDN / Nginx :3000 in Docker)
        │  REST JSON (/api/* + Bearer JWT)
        ▼
Java 21 + Spring Boot 3 Backend (:8085 on Render Docker)
  ├── Controller Layer   (AuthController, RaceController, RunnerController, TimingController, SyncController, StravaController, HealthController)
  ├── Service Layer      (AuthService, RaceService, RunnerService, TimingService, SyncOrchestratorService, RaceDiscoveryService, StravaService, EmailNotificationService)
  ├── Scheduler          (RaceSyncScheduler -> @Scheduled live polling & nightly 03:00 BG discovery)
  ├── Domain Layer       (Race hierarchy + registry, RaceTime VO, RankingStrategy, TimingImporter, TimingFeedProvider, RaceDiscoverySource, GpxClaimVerifier, ResultSanityValidator, Auth)
  └── Repository Layer   (RaceRepository, RunnerRepository, ResultRepository, SyncRepository, UserRepository -> raw Spring JDBC SQL)
        │  JDBC (parameterized SQL + PostgreSQL Views, Functions & Triggers)
        ▼
PostgreSQL 16 (14 Tables in 3NF, Render Managed DB / Docker :5433)
```

---

## 4. SOLID & Open/Closed Principle Proof (*ООП: бекенд с класове по SOLID*)

> **Rule demonstrated:** *„Нов вид без промяна в работещ клас"* (**Open/Closed Principle** — open for extension, closed for modification).

| SOLID Principle | Where It Lives in `backend/` | Concrete Proof |
|---|---|---|
| **S — Single Responsibility** | `AuthCodeGenerator`, `PasswordHasher`, `JwtTokenService`, `EmailNotificationService`, `ResultSanityValidator`, `BulgarianTransliterator`, `RaceSeriesNormalizer`, `GpxClaimVerifier` | Each domain helper owns one focused rule (e.g. `ResultSanityValidator` validates running plausibility without touching SQL or HTTP). |
| **O — Open/Closed (OCP)** | `TimingFeedProvider` (6 classes), `RaceDiscoverySource` (8 classes), `TimingImporter` (`CsvTimingImporter`, `PdfTimingImporter`), `RankingStrategy` (3 classes), `Race.registerRaceType(...)` | **Adding a new Bulgarian timing site, file format, ranking algorithm, or race type = adding 1 new class without editing `SyncOrchestratorService`, `RaceDiscoveryService`, `TimingService`, or `Race.create(...)`.** Verified by `SolidOcpArchitectureTest`. |
| **L — Liskov Substitution** | `RoadRace`, `TrailRace`, `TrackRace`, `CrossCountryRace` extending `Race`; all `TimingFeedProvider` / `TimingImporter` / `RankingStrategy` implementations | `RaceService` operates purely on `Race`, invoking `calculateDifficultyIndex(RaceDistance)` and `getSurfaceBadge()` polymorphically; every `TimingImporter` is safely substitutable via `supports()` + `parseBytes()`. |
| **I — Interface Segregation** | Narrow single-purpose interfaces: `TimingImporter` (2 core methods), `RankingStrategy<T>` (1 method), `TimingFeedProvider`, `RaceDiscoverySource`, and separate repositories per aggregate (`RaceRepository`, `RunnerRepository`, `ResultRepository`, `SyncRepository`, `UserRepository`) | No class is forced to implement unused methods; services depend only on the exact interface they need. |
| **D — Dependency Inversion** | `RaceService`, `RunnerService`, `TimingService`, `SyncOrchestratorService`, `RaceDiscoveryService`, `AuthService` | High-level services depend strictly on repository and domain interfaces injected by Spring constructor DI — never on `JdbcClient` or concrete parsers/adapters. |

### Four Live OCP Extension Points (*Нов вид без промяна в работещ клас*)

1. **New Timing Feed Platform (`TimingFeedProvider`):** Create a new `@Component implements TimingFeedProvider` (e.g. `SporthiveFeedProvider`, `RaceTrackingFeedProvider`). Spring injects it into `List<TimingFeedProvider>` in `SyncOrchestratorService` automatically — **0 lines changed** in `SyncOrchestratorService`.
2. **New Race Calendar Source (`RaceDiscoverySource`):** Create a new `@Component implements RaceDiscoverySource`. Spring injects it into `List<RaceDiscoverySource>` in `RaceDiscoveryService` automatically — **0 lines changed** in `RaceDiscoveryService`.
3. **New Result File Format (`TimingImporter`):** Create a new `@Component implements TimingImporter` (just as `PdfTimingImporter` joined `CsvTimingImporter`). `TimingService.importResultsByFormat(...)` resolves it dynamically via `supports(format)` — **0 lines changed** in `TimingService`.
4. **New Ranking Algorithm (`RankingStrategy<T>`):** Create a new class implementing `RankingStrategy<T>` (just as `DistanceEnduranceRankingStrategy` was added for 24h/Backyard Ultras alongside `StandardFinishRankingStrategy` and `LiveCheckpointRankingStrategy` — **0 lines changed** in existing strategies).

---

## 5. UML Class Diagram (Backend OOP Core)

```mermaid
classDiagram
    class Race {
        <<abstract>>
        -UUID id
        -String slug
        -String name
        -RaceStatus status
        -List~RaceDistance~ distances
        +registerRaceType(RaceSurface, RaceConstructor)$ void
        +create(...)$ Race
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

    class CrossCountryRace {
        +getSurface() RaceSurface
        +getSurfaceBadge() String
        +calculateDifficultyIndex(RaceDistance) int
    }

    class RaceDistance {
        -UUID id
        -String label
        -BigDecimal distanceKm
        -int elevationGainM
        -String rankingMode
        -Integer durationMinutes
        +isDistanceRanked() boolean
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

    class TimingImporter {
        <<interface>>
        +supports(String) boolean
        +parse(String) List~ParsedResultRow~
        +parseBytes(byte[]) List~ParsedResultRow~
    }

    class CsvTimingImporter
    class PdfTimingImporter

    class TimingFeedProvider {
        <<interface>>
        +getProviderKey() String
        +fetchUpdates(SyncContext) SyncPayload
    }

    class FiveKmRunFeedProvider
    class TracksportLiveFeedProvider
    class RaceResultFeedProvider
    class RaceTrackingFeedProvider
    class SporthiveFeedProvider
    class TrailSeriesFeedProvider

    class RaceDiscoverySource {
        <<interface>>
        +getSourceKey() String
        +discoverRaces(int) List~DiscoveredRace~
        +discoverHistoricalArchive(int, int) List~DiscoveredRace~
    }

    class FiveKmRunDiscoverySource
    class TracksportCalendarDiscoverySource
    class RaceTimingBgDiscoverySource
    class RaceTrackingDiscoverySource
    class BulgarianSporthiveMarathonsDiscoverySource
    class TrailSeriesDiscoverySource

    class RankingStrategy~T~ {
        <<interface>>
        +rank(List~T~) List~RankedItem~T~~
    }

    class StandardFinishRankingStrategy
    class LiveCheckpointRankingStrategy
    class DistanceEnduranceRankingStrategy

    Race <|-- RoadRace
    Race <|-- TrailRace
    Race <|-- TrackRace
    Race <|-- CrossCountryRace
    Race *-- RaceDistance

    TimingImporter <|.. CsvTimingImporter
    TimingImporter <|.. PdfTimingImporter

    TimingFeedProvider <|.. FiveKmRunFeedProvider
    TimingFeedProvider <|.. TracksportLiveFeedProvider
    TimingFeedProvider <|.. RaceResultFeedProvider
    TimingFeedProvider <|.. RaceTrackingFeedProvider
    TimingFeedProvider <|.. SporthiveFeedProvider
    TimingFeedProvider <|.. TrailSeriesFeedProvider

    RaceDiscoverySource <|.. FiveKmRunDiscoverySource
    RaceDiscoverySource <|.. TracksportCalendarDiscoverySource
    RaceDiscoverySource <|.. RaceTimingBgDiscoverySource
    RaceDiscoverySource <|.. RaceTrackingDiscoverySource
    RaceDiscoverySource <|.. BulgarianSporthiveMarathonsDiscoverySource
    RaceDiscoverySource <|.. TrailSeriesDiscoverySource

    RankingStrategy <|.. StandardFinishRankingStrategy
    RankingStrategy <|.. LiveCheckpointRankingStrategy
    RankingStrategy <|.. DistanceEnduranceRankingStrategy
```

---

## 6. Entity-Relationship Diagram (PostgreSQL 16 — 14 Tables in 3NF)

```mermaid
erDiagram
    RACE_SERIES ||--o{ RACES : "groups editions"
    USERS ||--o| RUNNERS : "claims"
    USERS ||--o{ AUTH_TOKENS : "verifies / resets"
    USERS ||--o{ CLAIM_REQUESTS : "submits"
    RUNNERS ||--o{ CLAIM_REQUESTS : "claimed via"
    RUNNERS ||--o{ PRIVACY_REMOVAL_REQUESTS : "opt-out via"
    USERS ||--o{ PRIVACY_REMOVAL_REQUESTS : "reviews"
    RACES ||--o{ RACE_DISTANCES : "has distances"
    RACE_DISTANCES ||--o{ RESULTS : "has entries"
    RUNNERS ||--o{ RESULTS : "participates in"
    RUNNERS ||--o{ PERSONAL_RECORDS : "logs verified PRs"
    RACE_DISTANCES ||--o{ CHECKPOINTS : "has checkpoints"
    RESULTS ||--o{ SPLIT_EVENTS : "records splits"
    CHECKPOINTS ||--o{ SPLIT_EVENTS : "logged at"
    RACE_DISTANCES ||--o{ SYNC_SOURCES : "configured feed"
    SYNC_SOURCES ||--o{ SYNC_RUNS : "audit log"

    RACE_SERIES {
        uuid id PK
        text slug UK
        text name
        text city
        text surface
    }

    USERS {
        uuid id PK
        text email UK
        text password_hash
        text display_name
        text role
        boolean email_verified
    }

    AUTH_TOKENS {
        uuid id PK
        uuid user_id FK
        text token_type
        text code_hash
        timestamptz expires_at
        timestamptz used_at
    }

    RACES {
        uuid id PK
        uuid series_id FK
        text slug UK
        text name
        text city
        int edition_year
        timestamptz start_date
        text surface
        text status
        text timing_source_url
    }

    RACE_DISTANCES {
        uuid id PK
        uuid race_id FK
        text label
        numeric distance_km
        int elevation_gain_m
        text ranking_mode
        int duration_minutes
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
        int races_count
        bigint strava_athlete_id
    }

    RESULTS {
        uuid id PK
        uuid race_distance_id FK
        uuid runner_id FK
        text bib_number
        text status
        bigint finish_time_ms
        numeric distance_achieved_km
        int laps_completed
        text category
    }

    CLAIM_REQUESTS {
        uuid id PK
        uuid runner_id FK
        uuid user_id FK
        uuid reviewed_by FK
        text method
        text status
        text proof_summary
    }

    PRIVACY_REMOVAL_REQUESTS {
        uuid id PK
        uuid runner_id FK
        text requester_name
        text requester_email
        text reason
        text status
        uuid reviewed_by FK
        timestamptz created_at
        timestamptz reviewed_at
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

## 7. REST API Specification (Phase 1: РС)

| Group | Method | Endpoint | Auth | Description |
|---|---|---|---|---|
| **Health** | `GET` | `/api/health` | Public | Database connectivity, race count & server timestamp |
| **Home** | `GET` | `/api/home` | Public | Results hub totals, live races, recent results with winners, upcoming starts & distance leaders |
| **Rankings** | `GET` | `/api/rankings?category=&gender=&year=&limit=` | Public | Deduplicated fastest official finishes across 5K, 10K, Half, Marathon, 50K & 100K |
| **Auth** | `POST` | `/api/auth/register` | Public | Register account (PBKDF2 hash), issue JWT & send 6-digit email verification code |
| **Auth** | `POST` | `/api/auth/login` | Public | Authenticate with email/password and return signed JWT + profile metadata |
| **Auth** | `GET` | `/api/auth/me` | Bearer JWT | Return current authenticated user, verification status & claimed runner |
| **Auth** | `POST` | `/api/auth/verify-email` | Bearer JWT | Verify email with single-use 6-digit SHA-256 code |
| **Auth** | `POST` | `/api/auth/resend-verification` | Bearer JWT | Resend verification code (60-second cooldown) |
| **Auth** | `POST` | `/api/auth/forgot-password` | Public | Request 6-digit password reset code (anti-enumeration response) |
| **Auth** | `POST` | `/api/auth/reset-password` | Public | Reset password with valid 6-digit code & new password |
| **Races** | `GET` | `/api/races?status=&surface=&q=` | Public | List Bulgarian races with surface difficulty index, series & distances |
| **Races** | `GET` | `/api/races/{slug}` | Public | Race detail, distances (`time`/`distance` mode), checkpoints, multi-year editions & course records |
| **Races** | `POST` | `/api/races` | Admin / Organizer | Create a new race, distances & default finish checkpoint |
| **Races** | `GET` | `/api/races/{slug}/leaderboard` | Public | Official leaderboard (time-ranked or distance/lap-ranked) with gender & search filters |
| **Races** | `GET` | `/api/races/{slug}/live` | Public | Live checkpoint standings from PostgreSQL `v_live_standings` |
| **Runners** | `GET` | `/api/runners?q=&city=&gender=&page=` | Public | Paginated Runners Hub search across Cyrillic & Latin names (`pg_trgm` GIN) |
| **Runners** | `POST` | `/api/runners` | Bearer JWT | Create and automatically claim a new athlete profile |
| **Runners** | `GET` | `/api/runners/{slug}` | Optional JWT | Runner profile, Best Recorded Times, 3-year race history & ownership flags |
| **Runners** | `POST` | `/api/runners/{slug}/claim/gpx` | Verified JWT | Instant profile claim by matching uploaded `.GPX` watch track to an official race |
| **Runners** | `POST` | `/api/runners/{slug}/claim/bib` | Verified JWT | Instant profile claim via official race bib / 5kmrun ID verification |
| **Runners** | `POST` | `/api/runners/{slug}/claim/request` | Verified JWT | Submit manual profile verification request for admin review |
| **Runners** | `GET` | `/api/runners/claims/pending` | Admin JWT | Review queue of pending profile claim requests |
| **Runners** | `POST` | `/api/runners/claims/{id}/review` | Admin JWT | Approve or reject a pending claim request |
| **Runners** | `PUT` | `/api/runners/{slug}` | Owner JWT | Update city, club, birth year & bio |
| **Runners** | `POST` | `/api/runners/{slug}/prs` | Owner JWT | Add a self-reported time record |
| **Runners** | `DELETE` | `/api/runners/{slug}/prs/{recordId}` | Owner JWT | Delete a custom time record |
| **Runners** | `DELETE` | `/api/runners/{slug}/results/{resultId}` | Owner JWT | Unlink a misattributed race result into a separate unclaimed entry |
| **Runners** | `PATCH` | `/api/runners/{slug}/privacy` | Owner JWT | Toggle GDPR `is_hidden` privacy mask |
| **Timing** | `POST` | `/api/timing/races/{slug}/import-csv` | Admin / Organizer | Bulk import CSV/TSV results via `TimingImporter` (`CsvTimingImporter`) |
| **Timing** | `POST` | `/api/timing/races/{slug}/import-pdf` | Admin / Organizer | Bulk import PDF protocol results via `TimingImporter` (`PdfTimingImporter`) |
| **Timing** | `POST` | `/api/timing/races/{slug}/splits` | Admin / Organizer | Record live volunteer checkpoint split |
| **Sync** | `GET` | `/api/sync/providers` | Admin / Organizer | List all registered `TimingFeedProvider` adapters |
| **Sync** | `GET` | `/api/sync/sources` | Admin / Organizer | List configured automated `sync_sources` |
| **Sync** | `POST` | `/api/sync/sources` | Admin / Organizer | Connect a timing feed provider to a race distance |
| **Sync** | `PATCH` | `/api/sync/sources/{id}/toggle` | Admin / Organizer | Enable/disable scheduled polling |
| **Sync** | `POST` | `/api/sync/sources/{id}/run` | Admin / Organizer | Trigger immediate manual sync and log audit entry |
| **Sync** | `GET` | `/api/sync/runs` | Admin / Organizer | View recent automated & manual sync logs |
| **Sync** | `POST` | `/api/sync/discover` | Admin / Organizer | Trigger immediate discovery across all `RaceDiscoverySource` implementations |
| **Sync** | `POST` | `/api/sync/backfill` | Admin / Organizer | Start asynchronous 3-year historical archive backfill job |
| **Sync** | `GET` | `/api/sync/backfill/status` | Admin / Organizer | Poll live background backfill progress |
| **Strava** | `GET` | `/api/strava/status` | Public | Check whether Strava OAuth2 credentials are configured |
| **Strava** | `GET` | `/api/strava/connect/{slug}` | Owner JWT | Start Strava OAuth2 flow for GPS-verified PRs & profile claiming |
| **Strava** | `POST` | `/api/strava/sync/{slug}` | Owner JWT | Sync GPS-recorded PRs from connected Strava account |
