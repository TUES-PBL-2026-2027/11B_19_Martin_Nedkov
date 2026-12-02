# RunHub (`runscore-bg`)

**RunHub** is an all-in-one platform for running in Bulgaria — unifying **multi-year race archives, upcoming calendars, live checkpoint tracking, a national runner directory, verified athlete profiles, shareable Story cards, and national distance rankings** in one place.

Built with **PostgreSQL 16 + Java 21 (Spring Boot 3 + raw JDBC) + React 19 (TypeScript + Tailwind CSS)** following **OOP**, **SOLID**, and **3NF** relational database design principles.

- **Live App:** https://runscore-bg.vercel.app
- **Live API Health:** https://runscore-bg-api.onrender.com/api/health

---

## 1. Product Design & Core Pillars

### A. Accounts vs. Official Runner Profiles (`users` ↔ `runners`)
RunHub separates **User Accounts** from **Public Runner Profiles** via an optional `1 : 1` foreign key (`runners.user_id`):
- **RunHub Account (`users`):** Requires only a **username** and email — no real name required. Anyone can create an account to use RunHub tools privately.
- **Official Runner Profile (`runners`):** Represents a real athlete compiled from official Bulgarian race results. A user only links/claims a runner profile (or creates one with their real race name in the **Runners** tab) if they want to manage their public bio, club, PRs, and privacy settings.
- **Role-Separated Consumer UX:** Regular visitors and runners never see admin/ingestion controls; **Organizer Studio (`/timing`)**, race creation, and feed sync triggers are strictly role-gated (`organizer` / `admin`) on both UI and API.

### B. Races Hub (`/` & `/races/:slug`) — Series, Yearly Editions & Live Splits
- **Upcoming First + Surface Filters:** Displays upcoming Bulgarian events first, filterable by **`Road` · `Trail` · `Track` · `Cross Country`** and city, with instant global search.
- **Race Series → Yearly Editions (`race_series` → `races`):** Recurring events (such as *Sofia Marathon*, *Vitosha 100*, *Pirin Ultra*, *Buhovo Half Marathon*, or weekly *5kmrun* parks) group cleanly under one parent Race Series so clicking an event shows **every year/edition it took place (`2026`, `2025`, `2024`…)**, **all-time course records (`♂` & `♀`)**, and distance leaderboards without flooding the main calendar.
- **Live Race Tracking:** Dedicated **Live** view with course checkpoint progress, split paces, gaps, and auto-refreshing standings.

### C. National Runners Directory (`/runners` & `/runners/:slug`)
- **Cross-Race Athlete History:** Aggregates all races a runner has participated in across Bulgaria (with Cyrillic ↔ Latin name normalization so `"Иван Петров"` and `"Ivan Petrov"` resolve consistently).
- **Personal Bests & Story Cards:** Automatically surfaces fastest official finishes per distance alongside custom PRs, and exports `1080×1920` 9:16 PNG **Instagram Story** cards in *Editorial*, *Carbon*, and transparent *Photo Sticker* styles.

### D. National Rankings & Records Tab *(Dedicated Module)*
- Kept clean and separate from everyday race/runner screens (inspired by AUB's Bulgarian records & rankings):
  - **Best Bulgarian Performances per Distance:** `5 km`, `10 km`, `Half Marathon`, `Marathon`, `50 km`, `100 km`, `Vitosha 100`, and major trail classics (`♂` & `♀`).
  - **Isolated Time & Gender Converter:** Optional marathon / distance equivalency and `♂ ↔ ♀` performance comparison tool housed strictly inside the dedicated Rankings/Converter view.

---

## 2. Diagnosed Engineering Problems & Architectural Fixes

| # | Real-World Problem | Why Naive Approaches Fail | RunHub Solution |
|---|---|---|---|
| **1** | **Same-Name Collisions** (*"The 15 Ivan Petrovs Problem"*) | Matching solely by name across 5–10 years merges a 19-year-old and a 55-year-old with the same name into a single corrupted profile. | Composite matching using **`normalized_name + gender + compatible birth_year / age category`** + persistent provider athlete IDs where available, plus an owner **"Not my result"** unlink action. |
| **2** | **Fake Profile Claims / Impersonation** | Checking a single bib number is weak if bibs are visible on public leaderboards; Strava's updated Developer Program requires a paid subscription and caps unreviewed apps at 1–10 athletes. | **100% Free Layered Verification:** **(a) `.GPX` / `.FIT` Watch File Proof** — runner uploads a raw GPS file from Garmin/Apple/Coros/Strava for any race on the profile, and the backend verifies timestamps, start location, and Haversine distance (unspoofable from public tables); **(b) Admin Approval Queue** fallback for track/historic athletes without GPS files. |
| **3** | **Dirty / Mixed-Sport External Feeds** | Multi-sport events (`Bike & Run`, MTB routes, duathlons, relays, kids' runs) imported from timing sites inject `2:00 /km` cycling speeds into running PRs and rankings. | Two-stage ingestion guard: **(a) Route/Category Keyword Filter** (`bike`, `mtb`, `вело`, `колоезд`, `duatlon`, `relay`, `щафета`) + **(b) World-Record Pace Gate** quarantining any result faster than world-record pace for its distance. |
| **4** | **Fragmented Multi-Year Bulgarian Data** | Road marathons, trail ultras, weekly park runs, and track championships live across different platforms and formats. | Pluggable `RaceDiscoverySource` & `TimingFeedProvider` adapters (Open/Closed Principle): `Tracksport.Live`, `RunBG Trail Series`, `my.raceresult.com` JSON feeds (major city marathons), `5kmrun` / `XLkmrun` (grouped by series), and structured admin CSV import for `БФЛА` Track & Cross-Country archives. |
| **5** | **Multi-Year Scale & Mobile UX** | 5–10 years of results (~500 editions, ~40k runners, ~250k finishes) slows down unindexed queries and breaks wide desktop tables on phones. | `<100 MB` 3NF PostgreSQL footprint with **100% FK index coverage**, partial finisher B-Tree indexes (`WHERE status = 'finished'`), server-side pagination, and **dual responsive views** (zero-horizontal-scroll mobile cards + full desktop tables). |

---

## 3. Step-by-Step Roadmap

- [x] **Foundation (Live):** 3NF PostgreSQL schema (7 SQL migrations), Java 21 Spring Boot raw JDBC API, JWT auth & role guards, mobile-first **RunHub** UI, 1080×1920 Story cards, multi-platform sync (`5kmrun`, `XLkmrun`, `Tracksport.Live`, `RunBG Trail Series`), Docker + GitHub Actions CI, live Render + Vercel deployment.
- [ ] **Step 1 — Race Series, Multi-Year Editions & Surface Expansion:** Add `race_series` (`1:N` yearly editions + course records), expand surfaces to `Road · Trail · Track · Cross Country`, show Upcoming first + Live sub-tab, and enforce the World-Record / Bike-route ingestion filter.
- [ ] **Step 2 — Scalable Runners Hub & Anti-Fake Claiming:** Paginated national runner directory, disambiguated athlete matching (`name + gender + birth year/category`), and `.GPX` GPS track upload verification + admin approval fallback.
- [ ] **Step 3 — Multi-Year Bulgarian Race Backfill:** `my.raceresult.com` adapter (`Sofia`, `Varna`, `Plovdiv`, `Stara Zagora` marathons across years) + historical trail/track archive imports.
- [ ] **Step 4 — Dedicated National Rankings & Records Tab:** Clean per-distance Bulgarian leaderboards & records (`♂` & `♀`) + isolated marathon/gender converter.

---

## 4. Project Structure

```text
runscore-bg/
├── .github/workflows/
│   ├── ci.yml                  # GitHub Actions CI (JUnit 5 tests, Vite TS build, Postgres SQL check)
│   └── race-day-keepalive.yml  # Weekend health-check ping keeping free cloud tier warm on race days
├── docker-compose.yml          # Full-stack Docker setup (Postgres 16 + Java Backend + Nginx Frontend)
├── render.yaml                 # Render Blueprint (Docker Java 21 API + Managed PostgreSQL)
├── db/
│   ├── init/                   # 01_schema.sql .. 07_remove_demo_live_race.sql (3NF schema, views, indexes)
│   └── queries/
│       ├── examples.sql        # Ready-to-run SQL demo queries
│       └── explain_analyze.sql # EXPLAIN (ANALYZE, BUFFERS) index benchmark script
├── backend/                    # Java 21 + Spring Boot 3 + raw PostgreSQL JDBC + 72 JUnit 5 tests
│   ├── Dockerfile              # Multi-stage JDK 21 build -> JRE 21 Alpine runtime
│   └── src/main/java/bg/runscore/
│       ├── config/             # CORS, DATABASE_URL parser, cloud DB bootstrapper
│       ├── domain/             # OOP models (Race hierarchy, RaceTime VO, Auth, Strava, Sync, Discovery)
│       ├── dto/                # Immutable API request/response records
│       ├── repository/         # Repository interfaces + Postgres JDBC implementations
│       ├── scheduler/          # @Scheduled live polling, nightly & Saturday post-race discovery
│       ├── service/            # Business logic, ownership & role guards
│       └── controller/         # REST API controllers + GlobalExceptionHandler + HealthController
├── frontend/                   # React 19 + Vite + TypeScript + Tailwind CSS v4
│   ├── Dockerfile              # Multi-stage Node 22 build -> Nginx 1.27 Alpine reverse proxy
│   ├── vercel.json             # SPA deep-link rewrite config for Vercel
│   └── src/
│       ├── api/client.ts       # Typed REST API client with Bearer JWT support
│       ├── context/            # AuthContext (JWT session state)
│       ├── utils/              # Canvas 2D 1080x1920 Instagram Story card renderer
│       ├── components/         # Navbar (global search), AuthModal, StoryShareModal, BrandLogo
│       └── pages/              # RacesPage, RaceDetailPage, RunnersPage, RunnerProfilePage, TimingHubPage
└── docs/
    ├── architecture.md         # System overview, OOP table, UML classDiagram, ER diagram & API docs
    ├── sql-report.md           # 3NF normalization, key cardinalities, 100% FK & partial indexing report
    └── deployment.md           # Cloud hosting guide (Render + Vercel + Neon Postgres)
```

---

## 5. Quick Start

### Option A — Full Stack with One Command (Docker)
Starts **PostgreSQL 16**, **Java 21 Backend (`:8085`)**, and **React + Nginx Frontend (`:3000`)** together:
```powershell
docker compose up --build -d
```
Open **http://localhost:3000**. *(Add `--profile tools` to also launch pgAdmin at `http://localhost:5051`.)*

### Option B — Local Development Mode
1. **Start PostgreSQL (`:5433`):**
   ```powershell
   docker compose up -d postgres
   ```
2. **Start Java 21 Backend (`:8085`):**
   ```powershell
   cd backend
   .\mvnw.cmd test          # Run all 72 JUnit 5 unit tests (22 test suites)
   .\mvnw.cmd spring-boot:run
   ```
3. **Start React Frontend (`:5173`):**
   ```powershell
   cd frontend
   npm install
   npm run dev
   ```
   Open **http://localhost:5173** — Vite proxies `/api/*` to port `8085`.

---

## 6. System Architecture (Layered One-Way Dependencies)

The backend enforces strict one-way dependencies (**Presentation -> Business Logic -> Data Access -> PostgreSQL 16**). The UI and REST controllers contain zero business rules and zero SQL, and the data store sits behind repository interfaces so PostgreSQL can be swapped without touching services.

```mermaid
flowchart TB
    UI["Presentation Layer<br/>React 19 PWA (frontend/) + REST Controllers (bg.runscore.controller)"]
    SCHED["Scheduler<br/>RaceSyncScheduler (@Scheduled polling & discovery)"]
    LOGIC["Business Logic Layer<br/>Services (bg.runscore.service) + OOP Domain (bg.runscore.domain)"]
    REPO["Data Access Layer<br/>Repository Interfaces -> Postgres*Repository JDBC (bg.runscore.repository)"]
    DB[("PostgreSQL 16<br/>13 tables in 3NF, views, triggers, pg_trgm indexes")]

    UI -->|"REST JSON / DTOs"| LOGIC
    SCHED -->|"triggers sync & discovery"| LOGIC
    LOGIC -->|"depends on interfaces"| REPO
    REPO -->|"parameterized Spring JDBC"| DB
```

---

## 7. Design Patterns

| Pattern | Problem | Why It Fits | Code Location |
|---|---|---|---|
| **Strategy** | Different race types rank finishers differently (lowest finish time vs. live checkpoint progress vs. furthest distance/laps in 24h/backyard ultras), and results arrive in multiple file formats (`CSV/TSV`, `PDF`). | Separates each ranking algorithm and parser behind a focused interface so new modes or formats plug in without modifying `TimingService` or existing strategies (Open/Closed Principle). | `RankingStrategy<T>` (`StandardFinishRankingStrategy`, `LiveCheckpointRankingStrategy`, `DistanceEnduranceRankingStrategy`) in `bg.runscore.domain.ranking`; `TimingImporter` (`CsvTimingImporter`, `PdfTimingImporter`) in `bg.runscore.domain.importer` |
| **Adapter** | Bulgarian timing platforms (`5kmrun.bg`, `Tracksport.Live`, `my.raceresult.com`, `MYLAPS Sporthive`, `TrailSeries.bg`, `Race-Tracking.com`) expose incompatible HTML/JSON/CSV/PDF schemas and endpoints. | Translates each external timing feed and race calendar into a unified internal `SyncPayload` / `DiscoveredRace` contract, isolating `SyncOrchestratorService` and `RaceDiscoveryService` from third-party formats. | `TimingFeedProvider` implementations in `bg.runscore.domain.sync.*`; `RaceDiscoverySource` implementations in `bg.runscore.domain.discovery.*` |
| **Factory Method / Registry** | Each race surface (`Road`, `Trail`, `Track`, `Cross Country`) requires its own concrete `Race` subclass with distinct surface difficulty calculations without hardcoding a `switch` statement in services or repositories. | `Race.registerRaceType(...)` + `Race.create(...)` dynamically instantiate the right polymorphic `Race` subclass from `RaceSurface`, keeping object creation decoupled and extensible. | `Race.registerRaceType(...)` & `Race.create(...)` in `bg.runscore.domain.model.Race` (`RoadRace`, `TrailRace`, `TrackRace`, `CrossCountryRace`) |
| **Repository** | Business services need to load/persist races, runners, results, sync logs, and users without embedding raw SQL or coupling domain logic to PostgreSQL JDBC details. | Defines persistence contracts as pure Java interfaces consumed via constructor injection, allowing the JDBC implementation to evolve or be mocked in unit tests independently of business logic. | `RaceRepository`, `RunnerRepository`, `ResultRepository`, `SyncRepository`, `UserRepository` & `Postgres*Repository` in `bg.runscore.repository.*` |

---

## 8. Documentation

- [Architecture, UML Class Diagram & ER Diagram](docs/architecture.md)
- [PostgreSQL Design, Key Cardinalities & Indexing Report](docs/sql-report.md)
- [Cloud Deployment Guide](docs/deployment.md)
