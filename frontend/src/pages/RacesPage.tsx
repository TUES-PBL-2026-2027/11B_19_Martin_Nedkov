import {
  ArrowRight,
  CheckCircle2,
  ChevronRight,
  Flame,
  MapPin,
  Mountain,
  Plus,
  Radio,
  RefreshCw,
  Search,
  Trophy,
  X,
} from 'lucide-react';
import { FormEvent, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api/client';
import { StatusBadge, SurfaceBadge } from '../components/StatusBadge';
import type { LiveStanding, RaceSummary } from '../types/api';

const STATUS_TABS = [
  { key: '', label: 'All' },
  { key: 'live', label: 'Live Now' },
  { key: 'upcoming', label: 'Upcoming' },
  { key: 'completed', label: 'Results' },
];

const SURFACE_FILTERS = [
  { key: '', label: 'All' },
  { key: 'road', label: 'Road' },
  { key: 'trail', label: 'Trail' },
  { key: 'track', label: 'Track' },
];

function formatDateBox(isoDate: string) {
  const date = new Date(isoDate);
  const day = date.toLocaleDateString('en-GB', { day: '2-digit' });
  const month = date.toLocaleDateString('en-GB', { month: 'short' }).toUpperCase();
  const year = date.getFullYear();
  return { day, month, year };
}

export function RacesPage() {
  const [races, setRaces] = useState<RaceSummary[]>([]);
  const [livePreview, setLivePreview] = useState<{
    race: RaceSummary;
    standings: LiveStanding[];
  } | null>(null);
  const [statusFilter, setStatusFilter] = useState('');
  const [surfaceFilter, setSurfaceFilter] = useState('');
  const [search, setSearch] = useState('');
  const [loading, setLoading] = useState(true);
  const [discovering, setDiscovering] = useState(false);
  const [discoveryNotice, setDiscoveryNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [showCreateModal, setShowCreateModal] = useState(false);

  const handleDiscoverAll = async () => {
    setDiscovering(true);
    setError(null);
    setDiscoveryNotice(null);
    try {
      const res = await api.discoverBulgarianRaces(12, true);
      setDiscoveryNotice(
        `Discovered ${res.racesDiscovered} Bulgarian races & synced ${res.finishersImported} official finishers (${res.sourceSummaries.join(' • ')})`
      );
      await loadRaces();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Auto-discovery failed');
    } finally {
      setDiscovering(false);
    }
  };

  const loadRaces = async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await api.listRaces({
        status: statusFilter || undefined,
        surface: surfaceFilter || undefined,
        q: search.trim() || undefined,
      });
      setRaces(data);

      // Load live spotlight preview for the first active live race
      const activeLive = data.find((r) => r.status === 'live');
      if (activeLive && statusFilter !== 'upcoming' && statusFilter !== 'completed') {
        try {
          const standings = await api.getLiveStandings(activeLive.slug);
          setLivePreview({ race: activeLive, standings });
        } catch {
          setLivePreview(null);
        }
      } else {
        setLivePreview(null);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load races');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    const timer = setTimeout(() => {
      void loadRaces();
    }, 150);
    return () => clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [statusFilter, surfaceFilter, search]);

  const liveRaces = races.filter((r) => r.status === 'live');
  const upcomingRaces = races.filter((r) => r.status === 'upcoming');
  const completedRaces = races.filter((r) => r.status === 'completed');

  const spotlightTotalKm = livePreview?.race.distances[0]?.distanceKm ?? 100;

  return (
    <div className="space-y-6">
      {/* Top Action Header */}
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-extrabold tracking-tight text-white sm:text-3xl">
            Bulgaria Race Center
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Live checkpoint tracking, unified race calendar, and official Bulgarian results.
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          <button
            onClick={() => void handleDiscoverAll()}
            disabled={discovering}
            className="inline-flex items-center justify-center gap-2 rounded-xl border border-emerald-500/40 bg-emerald-500/10 px-4 py-2.5 text-sm font-bold text-emerald-300 transition hover:bg-emerald-500/20 disabled:opacity-60"
          >
            <RefreshCw className={`h-4 w-4 ${discovering ? 'animate-spin' : ''}`} />
            {discovering ? 'Syncing BG Races...' : 'Auto-Sync BG Races'}
          </button>
          <button
            onClick={() => setShowCreateModal(true)}
            className="inline-flex items-center justify-center gap-2 rounded-xl bg-emerald-500 px-4 py-2.5 text-sm font-bold text-slate-950 shadow-lg shadow-emerald-500/20 transition hover:bg-emerald-400"
          >
            <Plus className="h-4 w-4" />
            Add Race
          </button>
        </div>
      </div>

      {discoveryNotice && (
        <div className="flex items-center gap-2 rounded-xl border border-emerald-500/30 bg-emerald-500/15 px-4 py-3 text-xs font-medium text-emerald-200">
          <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-400" />
          <span>{discoveryNotice}</span>
        </div>
      )}

      {/* Live Spotlight Scoreboard (SofaScore Hero) */}
      {livePreview && !loading && (
        <section className="relative overflow-hidden rounded-2xl border border-emerald-500/30 bg-gradient-to-br from-[#0f2222] via-[#101c2c] to-[#0e1522] p-5 shadow-2xl shadow-emerald-950/40">
          <div className="pointer-events-none absolute -right-16 -top-16 h-48 w-48 rounded-full bg-emerald-500/10 blur-3xl" />

          <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
            <div className="space-y-2">
              <div className="flex flex-wrap items-center gap-2">
                <StatusBadge status="live" />
                <SurfaceBadge
                  surface={livePreview.race.surface}
                  label={livePreview.race.surfaceBadge}
                />
                <span className="text-xs font-medium text-slate-400">
                  {livePreview.race.city} • {livePreview.race.distances[0]?.label}
                </span>
              </div>
              <h2 className="text-xl font-extrabold text-white sm:text-2xl">
                {livePreview.race.name}
              </h2>
              <p className="text-xs text-slate-400">
                Real-time checkpoint standings • Click to follow full course map &amp; splits
              </p>
            </div>

            <Link
              to={`/races/${livePreview.race.slug}`}
              className="inline-flex items-center justify-center gap-2 rounded-xl bg-emerald-500 px-4 py-2.5 text-sm font-extrabold text-slate-950 transition hover:bg-emerald-400"
            >
              <Radio className="h-4 w-4" />
              Watch Live Standings
              <ArrowRight className="h-4 w-4" />
            </Link>
          </div>

          {livePreview.standings.length > 0 && (
            <div className="mt-5 grid gap-2.5 sm:grid-cols-3">
              {livePreview.standings.slice(0, 3).map((leader) => {
                const pct = Math.min(
                  100,
                  Math.round((leader.lastCheckpointKm / spotlightTotalKm) * 100)
                );
                return (
                  <Link
                    key={`${leader.bibNumber}-${leader.liveRank}`}
                    to={`/races/${livePreview.race.slug}`}
                    className="rounded-xl border border-slate-700/60 bg-[#0b1320]/80 p-3.5 transition hover:border-emerald-500/40"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="inline-flex items-center gap-1.5 text-xs font-extrabold">
                        <span
                          className={`flex h-5 w-5 items-center justify-center rounded-full text-[11px] ${
                            leader.liveRank === 1
                              ? 'bg-amber-400 text-slate-950'
                              : leader.liveRank === 2
                                ? 'bg-slate-300 text-slate-950'
                                : 'bg-amber-700 text-white'
                          }`}
                        >
                          {leader.liveRank}
                        </span>
                        <span className="truncate text-white">{leader.runnerName}</span>
                      </span>
                      <span className="font-mono-time text-xs font-bold text-emerald-300">
                        {leader.elapsedFormatted}
                      </span>
                    </div>
                    <div className="mt-2 flex items-center justify-between text-[11px] text-slate-400">
                      <span className="truncate">{leader.lastCheckpointName}</span>
                      <span className="font-mono-time">
                        {leader.lastCheckpointKm}/{spotlightTotalKm} km
                      </span>
                    </div>
                    <div className="mt-1.5 h-1.5 w-full overflow-hidden rounded-full bg-slate-800">
                      <div
                        className="h-full rounded-full bg-gradient-to-r from-emerald-500 to-teal-300"
                        style={{ width: `${pct}%` }}
                      />
                    </div>
                  </Link>
                );
              })}
            </div>
          )}
        </section>
      )}

      {/* Compact Sticky Filter Strip */}
      <div className="flex flex-col gap-3 rounded-2xl border border-slate-800/90 bg-[#111927] p-3 lg:flex-row lg:items-center lg:justify-between">
        <div className="flex flex-wrap items-center gap-1">
          {STATUS_TABS.map((tab) => (
            <button
              key={tab.key}
              onClick={() => setStatusFilter(tab.key)}
              className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-bold transition ${
                statusFilter === tab.key
                  ? 'bg-emerald-500 text-slate-950'
                  : 'text-slate-400 hover:bg-slate-800 hover:text-slate-100'
              }`}
            >
              {tab.key === 'live' && (
                <span
                  className={`h-1.5 w-1.5 rounded-full ${
                    statusFilter === 'live' ? 'bg-slate-950' : 'animate-pulse bg-emerald-400'
                  }`}
                />
              )}
              {tab.label}
            </button>
          ))}
        </div>

        <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
          <div className="relative flex-1 sm:w-64">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-500" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search Sofia, Pirin, 5kmrun..."
              className="w-full rounded-xl border border-slate-700/80 bg-[#080d16] py-1.5 pl-9 pr-3 text-sm text-slate-100 placeholder-slate-500 outline-none focus:border-emerald-500/60"
            />
          </div>

          <div className="flex gap-1 rounded-xl border border-slate-800 bg-[#080d16] p-1">
            {SURFACE_FILTERS.map((sf) => (
              <button
                key={sf.key}
                onClick={() => setSurfaceFilter(sf.key)}
                className={`rounded-lg px-2.5 py-1 text-xs font-semibold transition ${
                  surfaceFilter === sf.key
                    ? 'bg-slate-200 text-slate-950'
                    : 'text-slate-400 hover:text-slate-100'
                }`}
              >
                {sf.label}
              </button>
            ))}
          </div>
        </div>
      </div>

      {/* Error */}
      {error && (
        <div className="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-200">
          {error} — make sure the Java backend (`localhost:8085`) and PostgreSQL are running.
        </div>
      )}

      {/* SofaScore-Style Grouped Event Rows */}
      {loading ? (
        <div className="space-y-3">
          {[1, 2, 3, 4].map((n) => (
            <div
              key={n}
              className="h-20 animate-pulse rounded-xl border border-slate-800 bg-[#111927]"
            />
          ))}
        </div>
      ) : races.length === 0 ? (
        <div className="rounded-2xl border border-slate-800 bg-[#111927] p-12 text-center text-slate-400">
          No Bulgarian races match your current filters.
        </div>
      ) : (
        <div className="space-y-6">
          {liveRaces.length > 0 && (
            <RaceSection title="Live Now" badgeCount={liveRaces.length} accent="emerald" races={liveRaces} />
          )}
          {upcomingRaces.length > 0 && (
            <RaceSection
              title="Upcoming Calendar"
              badgeCount={upcomingRaces.length}
              accent="sky"
              races={upcomingRaces}
            />
          )}
          {completedRaces.length > 0 && (
            <RaceSection
              title="Official Results"
              badgeCount={completedRaces.length}
              accent="slate"
              races={completedRaces}
            />
          )}
        </div>
      )}

      {showCreateModal && (
        <CreateRaceModal
          onClose={() => setShowCreateModal(false)}
          onCreated={() => {
            setShowCreateModal(false);
            void loadRaces();
          }}
        />
      )}
    </div>
  );
}

function RaceSection({
  title,
  badgeCount,
  accent,
  races,
}: {
  title: string;
  badgeCount: number;
  accent: 'emerald' | 'sky' | 'slate';
  races: RaceSummary[];
}) {
  const dotColor =
    accent === 'emerald'
      ? 'bg-emerald-400 animate-pulse'
      : accent === 'sky'
        ? 'bg-sky-400'
        : 'bg-slate-400';

  return (
    <section className="space-y-2.5">
      <div className="flex items-center justify-between px-1">
        <h2 className="flex items-center gap-2 text-xs font-extrabold uppercase tracking-widest text-slate-400">
          <span className={`h-2 w-2 rounded-full ${dotColor}`} />
          {title}
          <span className="rounded-full bg-slate-800 px-2 py-0.5 text-[10px] text-slate-300">
            {badgeCount}
          </span>
        </h2>
      </div>

      <div className="divide-y divide-slate-800/80 overflow-hidden rounded-2xl border border-slate-800/90 bg-[#111927]">
        {races.map((race) => {
          const { day, month, year } = formatDateBox(race.startDate);
          const maxElev = Math.max(0, ...race.distances.map((d) => d.elevationGainM));
          const stripeClass =
            race.status === 'live'
              ? 'bg-emerald-400'
              : race.surface === 'trail'
                ? 'bg-amber-400'
                : race.surface === 'track'
                  ? 'bg-purple-400'
                  : 'bg-sky-400';

          return (
            <Link
              key={race.id}
              to={`/races/${race.slug}`}
              className="group relative flex flex-col gap-3 p-4 pl-5 transition hover:bg-[#172235] sm:flex-row sm:items-center sm:justify-between"
            >
              {/* Left color indicator stripe */}
              <span className={`absolute inset-y-2.5 left-1.5 w-1 rounded-full ${stripeClass}`} />

              <div className="flex items-center gap-4">
                {/* Compact SofaScore Date Block */}
                <div className="flex w-14 shrink-0 flex-col items-center justify-center rounded-xl border border-slate-800 bg-[#0a101b] py-1.5 text-center">
                  <span className="text-[10px] font-bold uppercase tracking-wider text-slate-400">
                    {month}
                  </span>
                  <span className="font-mono-time text-lg font-extrabold leading-tight text-white">
                    {day}
                  </span>
                  <span className="text-[10px] text-slate-500">{year}</span>
                </div>

                {/* Title & Meta */}
                <div className="min-w-0">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="truncate text-base font-bold text-white transition group-hover:text-emerald-300">
                      {race.name}
                    </span>
                    {race.status === 'live' && <StatusBadge status="live" />}
                  </div>
                  <div className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-slate-400">
                    <span className="inline-flex items-center gap-1">
                      <MapPin className="h-3.5 w-3.5 text-slate-500" />
                      {race.city}
                    </span>
                    <SurfaceBadge surface={race.surface} label={race.surfaceBadge} />
                    {race.organizerName && (
                      <span className="hidden text-slate-500 md:inline">
                        • {race.organizerName}
                      </span>
                    )}
                  </div>
                </div>
              </div>

              {/* Right Metrics & Distance Chips */}
              <div className="flex items-center justify-between gap-3 sm:justify-end">
                <div className="flex flex-wrap items-center gap-1.5 sm:justify-end">
                  {race.distances.map((d) => (
                    <span
                      key={d.id}
                      className="rounded-lg border border-slate-700/80 bg-[#0a101b] px-2.5 py-1 font-mono-time text-xs font-semibold text-slate-200"
                    >
                      {d.label}
                    </span>
                  ))}
                  {maxElev >= 100 && (
                    <span className="inline-flex items-center gap-0.5 rounded-lg bg-amber-500/10 px-2 py-1 text-xs font-semibold text-amber-300">
                      <Mountain className="h-3.5 w-3.5" />+{maxElev}m
                    </span>
                  )}
                  <span
                    title="Polymorphic Difficulty Index"
                    className="hidden items-center gap-1 rounded-lg bg-slate-800/80 px-2 py-1 text-xs font-semibold text-slate-300 md:inline-flex"
                  >
                    {race.status === 'completed' ? (
                      <Trophy className="h-3.5 w-3.5 text-emerald-400" />
                    ) : (
                      <Flame className="h-3.5 w-3.5 text-amber-400" />
                    )}
                    {race.maxDifficultyIndex}
                  </span>
                </div>
                <ChevronRight className="h-5 w-5 shrink-0 text-slate-600 transition group-hover:translate-x-0.5 group-hover:text-emerald-400" />
              </div>
            </Link>
          );
        })}
      </div>
    </section>
  );
}

function CreateRaceModal({
  onClose,
  onCreated,
}: {
  onClose: () => void;
  onCreated: () => void;
}) {
  const [name, setName] = useState('');
  const [city, setCity] = useState('Sofia');
  const [surface, setSurface] = useState<'road' | 'trail' | 'track'>('road');
  const [status, setStatus] = useState<'upcoming' | 'live' | 'completed'>('upcoming');
  const [startDate, setStartDate] = useState('2027-05-15T09:00');
  const [distanceLabel, setDistanceLabel] = useState('10 km');
  const [distanceKm, setDistanceKm] = useState('10');
  const [elevationGainM, setElevationGainM] = useState('80');
  const [organizerName, setOrganizerName] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    setError(null);
    try {
      await api.createRace({
        name,
        city,
        surface,
        status,
        startDate: new Date(startDate).toISOString(),
        organizerName: organizerName || undefined,
        distances: [
          {
            label: distanceLabel,
            distanceKm: Number(distanceKm),
            elevationGainM: Number(elevationGainM),
          },
        ],
      });
      onCreated();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to create race');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm">
      <div className="w-full max-w-lg rounded-2xl border border-slate-700 bg-[#111927] p-6 shadow-2xl">
        <div className="flex items-center justify-between">
          <h2 className="text-lg font-bold text-white">Add Bulgarian Race</h2>
          <button onClick={onClose} className="rounded-lg p-1 text-slate-400 hover:bg-slate-800">
            <X className="h-5 w-5" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="mt-4 space-y-3.5">
          {error && (
            <p className="rounded-lg bg-rose-500/15 px-3 py-2 text-xs text-rose-200">{error}</p>
          )}
          <div>
            <label className="text-xs font-semibold text-slate-300">Race Name</label>
            <input
              required
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g. Varna Marathon 2027"
              className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
            />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-semibold text-slate-300">City</label>
              <input
                required
                value={city}
                onChange={(e) => setCity(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-300">Start Date</label>
              <input
                type="datetime-local"
                required
                value={startDate}
                onChange={(e) => setStartDate(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-semibold text-slate-300">Surface (OOP Race Type)</label>
              <select
                value={surface}
                onChange={(e) => setSurface(e.target.value as 'road' | 'trail' | 'track')}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              >
                <option value="road">RoadRace</option>
                <option value="trail">TrailRace</option>
                <option value="track">TrackRace</option>
              </select>
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-300">Status</label>
              <select
                value={status}
                onChange={(e) => setStatus(e.target.value as 'upcoming' | 'live' | 'completed')}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              >
                <option value="upcoming">Upcoming</option>
                <option value="live">Live</option>
                <option value="completed">Completed</option>
              </select>
            </div>
          </div>

          <div className="grid grid-cols-3 gap-3">
            <div>
              <label className="text-xs font-semibold text-slate-300">Distance Label</label>
              <input
                required
                value={distanceLabel}
                onChange={(e) => setDistanceLabel(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-300">Distance (km)</label>
              <input
                type="number"
                step="0.1"
                required
                value={distanceKm}
                onChange={(e) => setDistanceKm(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-300">Elevation (m)</label>
              <input
                type="number"
                required
                value={elevationGainM}
                onChange={(e) => setElevationGainM(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>
          </div>

          <div>
            <label className="text-xs font-semibold text-slate-300">Organizer (optional)</label>
            <input
              value={organizerName}
              onChange={(e) => setOrganizerName(e.target.value)}
              placeholder="e.g. Run Bulgaria"
              className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
            />
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={onClose}
              className="rounded-xl px-4 py-2 text-sm font-semibold text-slate-300 hover:bg-slate-800"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="rounded-xl bg-emerald-500 px-4 py-2 text-sm font-bold text-slate-950 hover:bg-emerald-400 disabled:opacity-60"
            >
              {submitting ? 'Saving...' : 'Create Race'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
