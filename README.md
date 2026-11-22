# RunScore BG

A fast, mobile-first hub for **Bulgarian running races, live checkpoint standings, unified results, and runner profiles (PBs)**.

Built as a full-stack **PostgreSQL + Java 21 (Spring Boot + JDBC) + React (TypeScript + Tailwind)** MVP following clean **OOP** and **SOLID** principles.

## Project Structure

```text
runscore-bg/
├── docker-compose.yml          # PostgreSQL 16 + optional pgAdmin
├── .env.example                # Environment variables template
├── db/
│   ├── init/
│   │   ├── 01_schema.sql       # 3NF tables, constraints, indexes, functions & views
│   │   └── 02_seed.sql         # Bulgarian races (Sofia Marathon, 5kmrun, Vitosha 100, Pirin Ultra)
│   └── queries/
│       └── examples.sql        # Ready-to-run SQL demo queries
├── backend/                    # Java 21 + Spring Boot 3 + raw PostgreSQL JDBC + JUnit 5
│   ├── mvnw / mvnw.cmd         # Maven Wrapper (no separate Maven install needed)
│   ├── pom.xml
│   └── src/
│       ├── main/java/bg/runscore/
│       │   ├── domain/         # OOP models (Race hierarchy, RaceTime VO, Strategies, Transliterator)
│       │   ├── dto/            # Immutable API request/response records
│       │   ├── repository/     # Repository interfaces + Postgres JDBC implementations
│       │   ├── service/        # Business logic layer
│       │   └── controller/     # REST API controllers + GlobalExceptionHandler
│       └── test/java/bg/runscore/domain/  # JUnit 5 OOP & domain unit tests
├── frontend/                   # React 19 + Vite + TypeScript + Tailwind CSS v4
│   └── src/
│       ├── api/client.ts       # Typed REST API client
│       ├── components/         # Navbar, StatusBadge, SurfaceBadge
│       └── pages/              # RacesPage, RaceDetailPage, RunnersPage, RunnerProfilePage, TimingHubPage
└── docs/
    └── architecture.md         # ER diagram, OOP breakdown & REST API overview
```

## Quick Start

### 1. Start PostgreSQL
**Option A — Docker (Recommended):**
```powershell
docker compose up -d
```
*(Automatically runs `db/init/01_schema.sql` and `db/init/02_seed.sql` on first start.)*

**Option B — Local PostgreSQL (no Docker):**
Create a database `runscore_bg` (user `runscore`, password `runscore_dev_pass`, or set `SPRING_DATASOURCE_URL`, `POSTGRES_USER`, `POSTGRES_PASSWORD`), then run `db/init/01_schema.sql` followed by `db/init/02_seed.sql`.

### 2. Run the Java 21 Backend (`http://localhost:8085`)
```powershell
cd backend
.\mvnw.cmd test          # Run JUnit 5 unit tests
.\mvnw.cmd spring-boot:run
```

### 3. Run the React Frontend (`http://localhost:5173`)
```powershell
cd frontend
npm install
npm run dev
```
Open `http://localhost:5173` — Vite automatically proxies `/api/*` requests to the Java backend on port `8085`.

## Key MVP Features

- **Bulgarian Race Calendar (`/`):** Filter by Live / Upcoming / Results and Road / Trail / Track, search by race or city, view polymorphic **Effort Index** badges, and add new races.
- **Race Detail & Live/Official Standings (`/races/:slug`):** Distance tabs, searchable leaderboard with gender filters, and auto-refreshing **Live Checkpoint Standings** (every 5s).
- **Unified Runner Profiles (`/runners` & `/runners/:slug`):** Search in **Cyrillic or Latin** (`Иван` / `ivan`), view Personal Bests across distances, full race history, and a working **GDPR Hide/Restore Profile** toggle.
- **Timing & CSV Importer Hub (`/timing`):**
  - **DIY Volunteer Checkpoint Tapper:** Record a runner's bib at any checkpoint and watch live standings update immediately.
  - **CSV Result Importer:** Bulk-import race results (with a one-click sample Bulgarian CSV) that automatically links Cyrillic/Latin names to runner profiles.
