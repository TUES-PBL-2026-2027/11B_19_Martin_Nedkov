# Architecture & School Subject Mapping

## Core Problem Solved
Bulgarian running events are fragmented across dozens of slow, inconsistent websites and timing providers. **RunScore BG** unifies:
1. A clean **Bulgarian Race Calendar** (road, trail, 5kmrun).
2. **Unified Leaderboards & Live Checkpoint Standings** (SofaScore-style).
3. **Runner Profiles & Personal Bests (PBs)** across different races, matching both Cyrillic and Latin spellings.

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

## How This Maps to School Subjects

### 1. Бази данни (Databases — PostgreSQL + Docker + SQL)
- **Containerized PostgreSQL 16** via `docker-compose.yml` with automatic init scripts (`/docker-entrypoint-initdb.d`).
- **3NF Relational Design** with primary keys, foreign keys (`ON DELETE CASCADE` / `RESTRICT`), `CHECK` constraints, and composite `UNIQUE` constraints.
- **Performance Indexes** on frequent lookups (`status + start_date`, `normalized_name`, leaderboard sort columns).
- **SQL Views, Custom Functions & Window Functions:** `RANK() OVER (PARTITION BY ...)`, `DISTINCT ON`, and aggregation queries in `db/init/01_schema.sql` and `db/queries/examples.sql`.

### 2. ООП (Object-Oriented Programming — Java)
When school OOP requirements are confirmed, a `backend-java/` (e.g., Spring Boot or pure Java + JDBC) service can connect directly to this exact PostgreSQL database and demonstrate core OOP principles naturally:
- **Inheritance & Polymorphism:** Abstract `Race` base class with `RoadRace` and `TrailRace` subclasses (different scoring/elevation logic).
- **Interfaces & Strategy Pattern:** `TimingFeedImporter` interface implemented by `CsvResultImporter`, `TracksportImporter`, `FiveKmRunImporter`.
- **Encapsulation & Layered Architecture:** Domain models (`Runner`, `Result`, `SplitEvent`), Repositories, and Services.

### 3. Разработка на софтуер (Software Development)
- Clean Git workflow, modular repo structure, environment config (`.env.example`), automated DB bootstrap with Docker, and a mobile-first JS/TS web frontend (`web/` — planned next) consuming the API/DB.
