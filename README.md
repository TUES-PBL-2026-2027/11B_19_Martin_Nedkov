# RunHub (`runscore-bg`)

Your all-in-one Bulgarian running hub — **races, live checkpoint standings, official results, athlete profiles, PR verification, and shareable Story cards**.

Built with **PostgreSQL 16 + Java 21 (Spring Boot 3 + raw JDBC) + React 19 (TypeScript + Tailwind CSS)** following clean **OOP**, **SOLID**, and **3NF** database design principles.

## Project Structure

```text
runscore-bg/
├── .github/workflows/ci.yml    # GitHub Actions CI (JUnit 5 tests, Vite TS build, Postgres SQL check)
├── docker-compose.yml          # Full-stack Docker setup (Postgres 16 + Java Backend + Nginx Frontend)
├── .env.example                # Environment variables template
├── db/
│   ├── init/                   # Auto-executed PostgreSQL schema, seed, automation, PR & auth migrations
│   └── queries/
│       ├── examples.sql        # Ready-to-run SQL demo queries
│       └── explain_analyze.sql # EXPLAIN (ANALYZE, BUFFERS) index benchmark script
├── backend/                    # Java 21 + Spring Boot 3 + raw PostgreSQL JDBC + JUnit 5
│   ├── Dockerfile              # Multi-stage JDK 21 build -> JRE 21 Alpine runtime
│   ├── mvnw / mvnw.cmd         # Maven Wrapper (no separate Maven install needed)
│   └── src/
│       ├── main/java/bg/runscore/
│       │   ├── domain/         # OOP models (Race hierarchy, RaceTime VO, Auth, Sync, Discovery)
│       │   ├── dto/            # Immutable API request/response records
│       │   ├── repository/     # Repository interfaces + Postgres JDBC implementations
│       │   ├── scheduler/      # @Scheduled automated polling & nightly BG discovery
│       │   ├── service/        # Business logic & ownership guards
│       │   └── controller/     # REST API controllers + GlobalExceptionHandler
│       └── test/java/bg/runscore/domain/  # 14 JUnit 5 unit tests
├── frontend/                   # React 19 + Vite + TypeScript + Tailwind CSS v4
│   ├── Dockerfile              # Multi-stage Node 22 build -> Nginx 1.27 Alpine reverse proxy
│   ├── nginx.conf              # Static SPA serving + /api/* proxy to Java backend
│   └── src/
│       ├── api/client.ts       # Typed REST API client with Bearer JWT support
│       ├── context/            # AuthContext (JWT session state)
│       ├── utils/              # Canvas 2D 1080x1920 Instagram Story card renderer
│       ├── components/         # Navbar (global search), AuthModal, StoryShareModal, BrandLogo
│       └── pages/              # RacesPage, RaceDetailPage, RunnersPage, RunnerProfilePage, TimingHubPage
└── docs/
    ├── architecture.md         # System overview, OOP table, UML classDiagram, ER diagram & API docs
    └── sql-report.md           # 3NF normalization, constraints, indexing strategy & PostgreSQL features
```

## Quick Start

### Option A — Full Stack with One Command (Docker)
Starts **PostgreSQL 16**, **Java 21 Backend (`:8085`)**, and **React + Nginx Frontend (`:3000`)** together:
```powershell
docker compose up --build -d
```
Then open **http://localhost:3000**. *(Add `--profile tools` to also launch pgAdmin at `http://localhost:5051`.)*

### Option B — Local Development Mode
1. **Start PostgreSQL (`:5433`):**
   ```powershell
   docker compose up -d postgres
   ```
2. **Start Java 21 Backend (`:8085`):**
   ```powershell
   cd backend
   .\mvnw.cmd test          # Run all 14 JUnit 5 unit tests
   .\mvnw.cmd spring-boot:run
   ```
3. **Start React Frontend (`:5173`):**
   ```powershell
   cd frontend
   npm install
   npm run dev
   ```
   Open **http://localhost:5173** — Vite proxies `/api/*` to the Java backend on port `8085`.

## Key Features

- **Real Bulgarian Auto-Discovery (`5kmrun.bg`, `XLkmrun`, `Tracksport.Live`):** Automatically discovers races across Sofia, Plovdiv, Varna, Burgas, Pleven, and trail events nationwide, importing official finishers into unified profiles with Cyrillic ↔ Latin matching.
- **Race Center & Paginated Leaderboards (`/` & `/races/:slug`):** Editorial sports layout with status/city/surface filters, distance tabs, Top 3 podiums, Gaps, Paces, and auto-refreshing Live Checkpoint standings.
- **User Accounts, Profile Claiming & Ownership (`POST /api/auth/*`, `/runners/:slug`):** PBKDF2 password hashing + stateless HMAC-SHA256 JWT auth; runners can claim their existing race results, edit bio/club, toggle GDPR privacy, and log PRs.
- **Anti-Cheat PR Verification & Strava OAuth2:** Distinguishes **Official Race**, **Strava Verified** (rejects manual Strava entries), and **Self-Reported** PR badges.
- **1080×1920 Instagram Story Cards:** Generate and download crisp 9:16 PNG race finish or athlete PR cards in **Editorial**, **Carbon**, or transparent **Photo Sticker** styles.
- **Organizer Studio (`/timing`):** Automated HTTP CSV & 5kmrun feed polling (`@Scheduled`), live mobile Checkpoint Tapper, and bulk CSV upload.

## School Documentation

- [Architecture, UML Class Diagram & ER Diagram](docs/architecture.md)
- [PostgreSQL Design, Indexing & SQL Report](docs/sql-report.md)

## Cloud Deployment

- **Render Blueprint (Java 21 API + PostgreSQL):** [`render.yaml`](render.yaml) — auto-initializes `db/init/*.sql`, exposes `GET /api/health`, and supports Neon/Railway `DATABASE_URL` URIs out of the box.
- **Vercel SPA Config:** [`frontend/vercel.json`](frontend/vercel.json)
- **Step-by-Step Hosting Guide:** [Cloud Deployment Guide](docs/deployment.md)
