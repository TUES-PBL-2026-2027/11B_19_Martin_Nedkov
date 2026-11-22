import { Calendar, ChevronRight, Flame, MapPin, Mountain, Plus, Search, X } from 'lucide-react';
import { FormEvent, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api/client';
import { StatusBadge, SurfaceBadge } from '../components/StatusBadge';
import type { RaceSummary } from '../types/api';

const STATUS_TABS = [
  { key: '', label: 'All' },
  { key: 'live', label: 'Live Now' },
  { key: 'upcoming', label: 'Upcoming' },
  { key: 'completed', label: 'Results' },
];

const SURFACE_FILTERS = [
  { key: '', label: 'All Surfaces' },
  { key: 'road', label: 'Road' },
  { key: 'trail', label: 'Trail' },
  { key: 'track', label: 'Track' },
];

export function RacesPage() {
  const [races, setRaces] = useState<RaceSummary[]>([]);
  const [statusFilter, setStatusFilter] = useState('');
  const [surfaceFilter, setSurfaceFilter] = useState('');
  const [search, setSearch] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [showCreateModal, setShowCreateModal] = useState(false);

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

  const liveCount = races.filter((r) => r.status === 'live').length;

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <p className="text-xs font-bold uppercase tracking-widest text-emerald-400">
            Bulgarian Running Hub
          </p>
          <h1 className="mt-1 text-2xl font-extrabold tracking-tight text-white sm:text-3xl">
            Races &amp; Live Standings
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Unified calendar, live checkpoint tracking, and official leaderboards across Bulgaria.
          </p>
        </div>
        <button
          onClick={() => setShowCreateModal(true)}
          className="inline-flex items-center justify-center gap-2 rounded-xl bg-emerald-500 px-4 py-2.5 text-sm font-bold text-slate-950 shadow-lg shadow-emerald-500/20 transition hover:bg-emerald-400"
        >
          <Plus className="h-4 w-4" />
          Add Race
        </button>
      </div>

      {/* Filters bar */}
      <div className="rounded-2xl border border-slate-800/90 bg-[#131c2b] p-4 shadow-xl">
        <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
          {/* Status tabs */}
          <div className="flex flex-wrap gap-1.5">
            {STATUS_TABS.map((tab) => (
              <button
                key={tab.key}
                onClick={() => setStatusFilter(tab.key)}
                className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-bold transition ${
                  statusFilter === tab.key
                    ? 'bg-emerald-500/20 text-emerald-300 ring-1 ring-emerald-500/40'
                    : 'bg-slate-800/70 text-slate-400 hover:text-slate-100'
                }`}
              >
                {tab.key === 'live' && (
                  <span className="h-1.5 w-1.5 animate-pulse rounded-full bg-emerald-400" />
                )}
                {tab.label}
                {tab.key === 'live' && liveCount > 0 && statusFilter === '' && (
                  <span className="rounded bg-emerald-500/20 px-1.5 text-[10px] text-emerald-300">
                    {liveCount}
                  </span>
                )}
              </button>
            ))}
          </div>

          {/* Search + surface */}
          <div className="flex flex-col gap-2 sm:flex-row">
            <div className="relative flex-1 sm:w-64">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-500" />
              <input
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Search Sofia, Pirin, 5kmrun..."
                className="w-full rounded-xl border border-slate-700/80 bg-[#0b111b] py-2 pl-9 pr-3 text-sm text-slate-100 placeholder-slate-500 outline-none focus:border-emerald-500/60"
              />
            </div>

            <div className="flex gap-1.5">
              {SURFACE_FILTERS.map((sf) => (
                <button
                  key={sf.key}
                  onClick={() => setSurfaceFilter(sf.key)}
                  className={`rounded-xl px-3 py-2 text-xs font-semibold transition ${
                    surfaceFilter === sf.key
                      ? 'bg-slate-100 text-slate-950'
                      : 'border border-slate-700/70 bg-[#0b111b] text-slate-300 hover:border-slate-600'
                  }`}
                >
                  {sf.label}
                </button>
              ))}
            </div>
          </div>
        </div>
      </div>

      {/* Content */}
      {error && (
        <div className="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-200">
          {error} — make sure the Java backend (`localhost:8080`) and PostgreSQL are running.
        </div>
      )}

      {loading ? (
        <div className="grid gap-4 md:grid-cols-2">
          {[1, 2, 3, 4].map((n) => (
            <div
              key={n}
              className="h-40 animate-pulse rounded-2xl border border-slate-800 bg-[#131c2b]/60"
            />
          ))}
        </div>
      ) : races.length === 0 ? (
        <div className="rounded-2xl border border-slate-800 bg-[#131c2b] p-10 text-center text-slate-400">
          No races match your current filters.
        </div>
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          {races.map((race) => (
            <Link
              key={race.id}
              to={`/races/${race.slug}`}
              className="group flex flex-col justify-between rounded-2xl border border-slate-800/90 bg-[#131c2b] p-5 transition hover:border-emerald-500/40 hover:bg-[#162133]"
            >
              <div>
                <div className="flex items-start justify-between gap-2">
                  <div className="flex flex-wrap items-center gap-2">
                    <StatusBadge status={race.status} />
                    <SurfaceBadge surface={race.surface} label={race.surfaceBadge} />
                  </div>
                  <span
                    title="Polymorphic Difficulty Index (RoadRace vs TrailRace vs TrackRace)"
                    className="inline-flex items-center gap-1 rounded-lg bg-slate-800/80 px-2 py-1 text-xs font-semibold text-slate-300"
                  >
                    <Flame className="h-3.5 w-3.5 text-amber-400" />
                    Effort {race.maxDifficultyIndex}
                  </span>
                </div>

                <h2 className="mt-3 text-lg font-bold text-white transition group-hover:text-emerald-300">
                  {race.name}
                </h2>

                <div className="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-slate-400">
                  <span className="inline-flex items-center gap-1">
                    <MapPin className="h-3.5 w-3.5 text-slate-500" />
                    {race.city}
                    {race.region && race.region !== race.city ? `, ${race.region}` : ''}
                  </span>
                  <span className="inline-flex items-center gap-1">
                    <Calendar className="h-3.5 w-3.5 text-slate-500" />
                    {new Date(race.startDate).toLocaleDateString('bg-BG', {
                      day: '2-digit',
                      month: 'short',
                      year: 'numeric',
                    })}
                  </span>
                </div>
              </div>

              <div className="mt-4 flex items-end justify-between gap-3 border-t border-slate-800/80 pt-3">
                <div className="flex flex-wrap gap-1.5">
                  {race.distances.map((d) => (
                    <span
                      key={d.id}
                      className="inline-flex items-center gap-1 rounded-md bg-[#0b111b] px-2.5 py-1 text-xs font-semibold text-slate-200 ring-1 ring-slate-700/80"
                    >
                      {d.label}
                      {d.elevationGainM > 0 && (
                        <span className="inline-flex items-center text-[10px] text-amber-400">
                          <Mountain className="mr-0.5 h-3 w-3" />+{d.elevationGainM}m
                        </span>
                      )}
                    </span>
                  ))}
                </div>
                <ChevronRight className="h-5 w-5 shrink-0 text-slate-500 transition group-hover:translate-x-0.5 group-hover:text-emerald-400" />
              </div>
            </Link>
          ))}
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
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm">
      <div className="w-full max-w-lg rounded-2xl border border-slate-700 bg-[#131c2b] p-6 shadow-2xl">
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
              className="mt-1 w-full rounded-xl border border-slate-700 bg-[#0b111b] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
            />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-semibold text-slate-300">City</label>
              <input
                required
                value={city}
                onChange={(e) => setCity(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#0b111b] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-300">Start Date</label>
              <input
                type="datetime-local"
                required
                value={startDate}
                onChange={(e) => setStartDate(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#0b111b] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-semibold text-slate-300">Surface (OOP Race Type)</label>
              <select
                value={surface}
                onChange={(e) => setSurface(e.target.value as 'road' | 'trail' | 'track')}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#0b111b] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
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
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#0b111b] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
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
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#0b111b] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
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
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#0b111b] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-300">Elevation (m)</label>
              <input
                type="number"
                required
                value={elevationGainM}
                onChange={(e) => setElevationGainM(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#0b111b] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>
          </div>

          <div>
            <label className="text-xs font-semibold text-slate-300">Organizer (optional)</label>
            <input
              value={organizerName}
              onChange={(e) => setOrganizerName(e.target.value)}
              placeholder="e.g. Run Bulgaria"
              className="mt-1 w-full rounded-xl border border-slate-700 bg-[#0b111b] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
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
