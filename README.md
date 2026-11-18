# RunScore BG

A fast, mobile-first hub for **Bulgarian running races, live checkpoint standings, unified results, and runner profiles (PBs)**.

Built with **PostgreSQL + Docker + SQL** as the core database layer, ready to connect with a **JS/TS frontend** (`web/`) and/or a **Java OOP backend** (`backend-java/`).

## Project Structure

```text
runscore-bg/
├── docker-compose.yml          # PostgreSQL 16 + optional pgAdmin
├── .env.example                # Environment variables template
├── db/
│   ├── init/
│   │   ├── 01_schema.sql       # Tables, constraints, indexes, functions & views
│   │   └── 02_seed.sql         # Sample Bulgarian races, runners, results & live splits
│   └── queries/
│       └── examples.sql        # Ready-to-run SQL queries for leaderboards, live ranks & PBs
└── docs/
    └── architecture.md         # ER diagram & school-subject mapping
```

## Quick Start (Docker + PostgreSQL)

1. Make sure **Docker Desktop** is running.
2. Copy the environment file (optional — defaults work out of the box):
   ```powershell
   Copy-Item .env.example .env
   ```
3. Start PostgreSQL (this automatically runs `01_schema.sql` and `02_seed.sql` on first launch):
   ```powershell
   docker compose up -d
   ```
4. Test the database with the example queries:
   ```powershell
   Get-Content db/queries/examples.sql | docker exec -i runscore_bg_postgres psql -U runscore -d runscore_bg
   ```
5. *(Optional)* Start **pgAdmin** for a visual database UI at `http://localhost:5050`:
   ```powershell
   docker compose --profile tools up -d
   ```

> **Resetting the DB after editing `db/init/*.sql`:**
> ```powershell
> docker compose down -v
> docker compose up -d
> ```

## Roadmap

- [x] PostgreSQL + Docker foundation, relational schema, views & Bulgarian seed data
- [ ] Next.js (TypeScript + Tailwind) mobile-first web app (Calendar, Leaderboards, Runner Profiles)
- [ ] CSV result importer (with Cyrillic ↔ Latin name normalization)
- [ ] DIY volunteer live checkpoint timing screen
- [ ] Java OOP backend / timing-importer module (for school OOP requirements)
