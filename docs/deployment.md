# Deploying RunScore BG Live

This guide covers deploying **RunScore BG** so you can open it on your phone from anywhere — **free of charge and without needing a credit card** for the initial setup.

---

## 1. Recommended Free Stack: Render (API + DB) + Vercel (Frontend)

### Step A — Deploy the Backend & PostgreSQL on Render (1 Click via Blueprint)

The repository includes a [`render.yaml`](../render.yaml) Blueprint in the repo root.

1. Go to [dashboard.render.com](https://dashboard.render.com) and sign in with **GitHub**.
2. Click **New + → Blueprint**.
3. Select the **`MNedkov09/runscore-bg`** repository (`main` branch).
4. Render detects `render.yaml` automatically (`runscore-bg-db` Free PostgreSQL + `runscore-bg-api` Docker Web Service in **Frankfurt**). Click **Apply**.
5. Wait ~4–6 minutes for the Docker build and first startup:
   - `DB_AUTO_INIT=true` automatically initializes all 5 SQL scripts from `db/init/` on first boot.
   - `DISCOVER_ON_STARTUP=true` asynchronously imports live Bulgarian races (`5kmrun.bg`, `XLkmrun`, `Tracksport.Live`).
   - `JWT_SECRET` is generated automatically.
6. Copy your backend URL (e.g. `https://runscore-bg-api.onrender.com`) and verify it in a browser:
   ```text
   https://runscore-bg-api.onrender.com/api/health
   ```
   Expected JSON: `{"status":"ok","database":"up","racesCount":...}`.

---

### Step B — Deploy the React Frontend on Vercel

1. Go to [vercel.com](https://vercel.com) and sign in with **GitHub**.
2. Click **Add New → Project** and import **`MNedkov09/runscore-bg`**.
3. Set **Root Directory** to **`frontend`** (important!). Vercel auto-detects **Vite** (`npm run build` → `dist/`) and uses [`frontend/vercel.json`](../frontend/vercel.json) so direct links like `/races/5kmrun-...` never 404.
4. Under **Environment Variables**, add:
   - Name: `VITE_API_BASE`
   - Value: `https://runscore-bg-api.onrender.com` *(your exact Render URL, with no trailing slash)*
5. Click **Deploy**. Copy your live Vercel URL (e.g. `https://runscore-bg.vercel.app`).

---

### Step C — Lock In Exact Origin on Render

In Render → **`runscore-bg-api`** → **Environment**, verify/update:
- `FRONTEND_URL` = `https://runscore-bg.vercel.app` *(used for Strava OAuth redirect)*
- `CORS_ALLOWED_ORIGINS` = `https://runscore-bg.vercel.app,https://*.vercel.app`

---

## 2. Keeping PostgreSQL Free Forever (Neon Upgrade)

Render's free PostgreSQL tier expires **30 days** after creation. Whenever you want permanent free PostgreSQL (0.5 GB free tier, no expiry, no card):

1. Create a free project in **EU Central (Frankfurt)** at [neon.tech](https://neon.tech).
2. Copy the PostgreSQL connection string (`postgresql://...sslmode=require`).
3. In Render → **`runscore-bg-api`** → **Environment**, add:
   - `DATABASE_URL` = `<your-neon-postgresql-url>`
   - Ensure `DB_AUTO_INIT=true` and `DISCOVER_ON_STARTUP=true`
4. Remove or clear `POSTGRES_HOST` / `POSTGRES_PORT` / `POSTGRES_DB` / `POSTGRES_USER` / `POSTGRES_PASSWORD` (if using Render DB) and redeploy. `DatabaseUrlEnvironmentPostProcessor` automatically converts `postgresql://...` into Spring JDBC properties and bootstraps the schema on boot.

---

## 3. Automated Race-Day Keep-Alive & Post-Race Sync

Free Render web services sleep after **15 minutes without traffic** (first wake-up takes ~30–50 seconds).

The repository includes [`.github/workflows/race-day-keepalive.yml`](../.github/workflows/race-day-keepalive.yml) so you never have to wake the server manually before a race:
- **Weekend Race Hours (`*/10 6-13 * * 6,0`):** Pings `GET /api/health` every **10 minutes** on Saturdays and Sundays (`08:00–15:50 Sofia EET`) so the backend stays hot when runners open it on their phones.
- **Saturday Post-Race Sync (`15 9,10,11 * * 6`):** Automatically calls `POST /api/sync/discover?maxEvents=12&syncResults=true` after Saturday `5kmrun` finishes so fresh results appear automatically.

To activate it once your Render backend is live, set the `API_BASE_URL` GitHub Actions repository variable:

```powershell
gh variable set API_BASE_URL --body "https://runscore-bg-api.onrender.com"
```

*(If you also want 24/7 keep-alive on weekdays, add a free monitor on [cron-job.org](https://cron-job.org) or [uptimerobot.com](https://uptimerobot.com) pinging `GET https://runscore-bg-api.onrender.com/api/health` every 10 minutes.)*

---

## 4. Optional Production Strava OAuth

To allow runners to verify Strava PRs on the live URL:
1. Open [strava.com/settings/api](https://www.strava.com/settings/api).
2. Set **Authorization Callback Domain** to your Render domain (e.g. `runscore-bg-api.onrender.com`).
3. Add these environment variables to `runscore-bg-api` on Render:
   - `STRAVA_CLIENT_ID`
   - `STRAVA_CLIENT_SECRET`
   - `STRAVA_REDIRECT_URI` = `https://runscore-bg-api.onrender.com/api/strava/callback`

---

## 5. Alternative: Full-Stack Docker Compose on a VPS

If you later host on a Linux VPS (e.g., Hetzner or DigitalOcean via GitHub Student Developer Pack):

```bash
git clone https://github.com/MNedkov09/runscore-bg.git
cd runscore-bg
cp .env.example .env
# Edit JWT_SECRET, POSTGRES_PASSWORD, CORS_ALLOWED_ORIGINS, FRONTEND_URL
docker compose up --build -d
```

Put Caddy or Nginx in front of port `3000` for automatic HTTPS.
