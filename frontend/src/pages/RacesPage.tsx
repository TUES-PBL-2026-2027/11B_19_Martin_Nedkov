import {
  ArrowRight,
  CheckCircle2,
  ChevronRight,
  Loader2,
  MapPin,
  Plus,
  Radio,
  RefreshCw,
  Search,
  X,
} from 'lucide-react';
import { FormEvent, useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { api } from '../api/client';
import { LoadingNotice } from '../components/LoadingNotice';
import { StatusBadge } from '../components/StatusBadge';
import { useAuth } from '../context/AuthContext';
import type { LiveStanding, RaceSummary, RaceSurfaceType } from '../types/api';
import { readCache, writeCache } from '../utils/apiCache';
import { usePageMeta } from '../utils/seo';

type RaceTabKey = 'completed' | 'upcoming' | 'live';

const STATUS_TABS: Array<{ key: RaceTabKey; label: string }> = [
  { key: 'completed', label: 'Results' },
  { key: 'upcoming', label: 'Upcoming' },
  { key: 'live', label: 'Live' },
];

const CITY_PILLS = ['All', 'Sofia', 'Plovdiv', 'Varna', 'Burgas', 'Pleven'];

const YEAR_PILLS = ['All', '2026', '2025', '2024', '2023', '2022'];

const SURFACE_FILTERS: Array<{
  key: '' | RaceSurfaceType;
  label: string;
  dotColor?: string;
  activeClass: string;
}> = [
  { key: '', label: 'All', activeClass: 'bg-white text-neutral-900 shadow-xs' },
  {
    key: 'road',
    label: 'Road',
    dotColor: 'bg-sky-600',
    activeClass: 'bg-sky-50 text-sky-800 ring-1 ring-sky-200 shadow-xs',
  },
  {
    key: 'trail',
    label: 'Trail',
    dotColor: 'bg-[#B45309]',
    activeClass: 'bg-amber-50 text-[#B45309] ring-1 ring-amber-200 shadow-xs',
  },
  {
    key: 'track',
    label: 'Track',
    dotColor: 'bg-indigo-600',
    activeClass: 'bg-indigo-50 text-indigo-800 ring-1 ring-indigo-200 shadow-xs',
  },
  {
    key: 'cross_country',
    label: 'Cross Country',
    dotColor: 'bg-emerald-600',
    activeClass: 'bg-emerald-50 text-emerald-800 ring-1 ring-emerald-200 shadow-xs',
  },
];

function groupCompletedBySeries(races: RaceSummary[]): RaceSummary[] {
  const seen = new Set<string>();
  const grouped: RaceSummary[] = [];
  for (const race of races) {
    const key = race.seriesSlug ? `${race.seriesSlug}` : race.id;
    if (seen.has(key)) continue;
    seen.add(key);
    grouped.push(race);
  }
  return grouped;
}

function formatCompactDate(isoDate: string) {
  const date = new Date(isoDate);
  const day = date.toLocaleDateString('en-GB', { day: '2-digit' });
  const month = date.toLocaleDateString('en-GB', { month: 'short' });
  return { day, month };
}

function formatDistancesSummary(race: RaceSummary): string {
  if (!race.distances || race.distances.length === 0) return '—';
  if (race.distances.length === 1) return race.distances[0].label;
  const allKm = race.distances.every((d) => d.label.toLowerCase().endsWith(' km'));
  if (allKm) {
    return race.distances.map((d) => d.label.replace(/\s*km$/i, '')).join(' / ') + ' km';
  }
  return race.distances.map((d) => d.label.replace(/\s+Run$/i, '')).join(' / ');
}

export function RacesPage() {
  usePageMeta({
    title: 'Bulgarian Races & Results — RunHub Bulgaria',
    description:
      'Browse upcoming and completed Bulgarian running races across road, trail, track, and cross country with official results and live splits.',
    canonicalPath: '/races',
  });
  const { user } = useAuth();
  const [searchParams, setSearchParams] = useSearchParams();
  const tabParam = searchParams.get('tab');
  const initialTab: RaceTabKey =
    tabParam === 'upcoming' ? 'upcoming' : tabParam === 'live' ? 'live' : 'completed';

  const initialCachedRaces = readCache<RaceSummary[]>('races:all', 1000 * 60 * 60 * 12, true);
  const [races, setRaces] = useState<RaceSummary[]>(initialCachedRaces ?? []);
  const [livePreview, setLivePreview] = useState<{
    race: RaceSummary;
    standings: LiveStanding[];
  } | null>(null);
  const [statusFilter, setStatusFilter] = useState<RaceTabKey>(initialTab);
  const [surfaceFilter, setSurfaceFilter] = useState('');
  const [cityFilter, setCityFilter] = useState('All');
  const [yearFilter, setYearFilter] = useState('All');
  const [search, setSearch] = useState('');
  const [loading, setLoading] = useState(!initialCachedRaces);
  const [refreshing, setRefreshing] = useState(Boolean(initialCachedRaces));
  const [discovering, setDiscovering] = useState(false);
  const [discoveryNotice, setDiscoveryNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [showCreateModal, setShowCreateModal] = useState(false);

  useEffect(() => {
    const t = searchParams.get('tab');
    const nextTab: RaceTabKey =
      t === 'upcoming' ? 'upcoming' : t === 'live' ? 'live' : 'completed';
    setStatusFilter(nextTab);
  }, [searchParams]);

  const handleTabChange = (nextTab: RaceTabKey) => {
    setStatusFilter(nextTab);
    if (nextTab === 'completed') {
      if (searchParams.has('tab')) {
        setSearchParams({}, { replace: true });
      }
    } else {
      setSearchParams({ tab: nextTab }, { replace: true });
    }
  };

  const loadRaces = async () => {
    const isDefaultQuery = !surfaceFilter && !search.trim();
    const cacheKey = isDefaultQuery
      ? 'races:all'
      : `races:${surfaceFilter}|${search.trim().toLowerCase()}`;
    const cached = readCache<RaceSummary[]>(cacheKey, 1000 * 60 * 60 * 12, isDefaultQuery);
    if (cached && cached.length > 0) {
      setRaces(cached);
      setLoading(false);
      setRefreshing(true);
    } else {
      setLoading(true);
      setRefreshing(false);
    }
    setError(null);
    try {
      const data = await api.listRaces({
        surface: surfaceFilter || undefined,
        q: search.trim() || undefined,
      });
      setRaces(data);
      writeCache(cacheKey, data, isDefaultQuery);

      const activeLive = data.find((r) => r.status === 'live');
      if (activeLive) {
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
      if (!cached || cached.length === 0) {
        setError(err instanceof Error ? err.message : 'Could not load races');
      }
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  };

  useEffect(() => {
    const timer = setTimeout(() => {
      void loadRaces();
    }, 150);
    return () => clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [surfaceFilter, search]);

  const handleDiscoverAll = async () => {
    setDiscovering(true);
    setError(null);
    setDiscoveryNotice(null);
    try {
      const res = await api.discoverBulgarianRaces(12, true);
      setDiscoveryNotice(
        `Synced ${res.racesDiscovered} races and ${res.finishersImported} official results across Bulgaria.`
      );
      await loadRaces();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Sync failed');
    } finally {
      setDiscovering(false);
    }
  };

  const cityFilteredRaces =
    cityFilter === 'All'
      ? races
      : races.filter((r) => r.city.toLowerCase().includes(cityFilter.toLowerCase()));

  const liveRaces = cityFilteredRaces.filter((r) => r.status === 'live');
  const upcomingRaces = cityFilteredRaces.filter((r) => r.status === 'upcoming');
  const completedBase = cityFilteredRaces.filter((r) => r.status === 'completed');
  const completedRaces =
    yearFilter === 'All'
      ? groupCompletedBySeries(completedBase)
      : completedBase.filter((r) => {
          const yr = r.editionYear ?? new Date(r.startDate).getFullYear();
          return String(yr) === yearFilter;
        });

  const activeTabRaces =
    statusFilter === 'completed'
      ? completedRaces
      : statusFilter === 'upcoming'
        ? upcomingRaces
        : liveRaces;
  const activeTabTitle =
    statusFilter === 'completed'
      ? 'Official Results'
      : statusFilter === 'upcoming'
        ? 'Upcoming Races'
        : 'Live Now';

  const spotlightTotalKm = livePreview?.race.distances[0]?.distanceKm ?? 100;
  const canManageRaces = user?.role === 'admin' || user?.role === 'organizer';

  return (
    <div className="space-y-6">
      {/* Header Row */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div className="flex items-center gap-2.5">
          <h1 className="text-xl font-extrabold tracking-tight text-neutral-900 sm:text-[28px]">
            Bulgarian Races
          </h1>
          {refreshing && (
            <span className="inline-flex items-center gap-1.5 rounded-full bg-white px-2.5 py-0.5 text-[11px] font-semibold text-neutral-500 ring-1 ring-neutral-200">
              <Loader2 className="h-3 w-3 animate-spin text-[#FC4C02]" />
              Updating...
            </span>
          )}
        </div>

        {canManageRaces && (
          <div className="grid grid-cols-2 gap-2 sm:flex sm:flex-wrap sm:items-center">
            <button
              type="button"
              onClick={() => void handleDiscoverAll()}
              disabled={discovering}
              className="inline-flex items-center justify-center gap-1.5 rounded-xl border border-neutral-200 bg-white px-3.5 py-2.5 text-xs font-bold text-neutral-700 shadow-[0_1px_2px_rgba(0,0,0,0.04)] transition hover:border-neutral-300 hover:bg-neutral-50 active:bg-neutral-100 disabled:opacity-60 sm:py-2"
            >
              <RefreshCw className={`h-3.5 w-3.5 text-[#FC4C02] ${discovering ? 'animate-spin' : ''}`} />
              {discovering ? 'Syncing...' : 'Sync latest'}
            </button>
            <button
              type="button"
              onClick={() => setShowCreateModal(true)}
              className="inline-flex items-center justify-center gap-1.5 rounded-xl bg-[#FC4C02] px-3.5 py-2.5 text-xs font-bold text-white shadow-[0_1px_2px_rgba(0,0,0,0.08)] transition hover:bg-[#E04300] active:bg-[#CC3B00] sm:py-2"
            >
              <Plus className="h-3.5 w-3.5" />
              Add race
            </button>
          </div>
        )}
      </div>

      {discoveryNotice && (
        <div className="flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-2.5 text-xs font-medium text-emerald-800">
          <CheckCircle2 className="h-4 w-4 shrink-0 text-[#15803D]" />
          <span>{discoveryNotice}</span>
        </div>
      )}

      {error && (
        <div className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
          {error}
        </div>
      )}

      {/* Mobile Live Race Banner */}
      {livePreview && (
        <Link
          to={`/races/${livePreview.race.slug}`}
          className="flex items-center justify-between gap-3 rounded-2xl border border-orange-200 bg-gradient-to-r from-orange-50 via-white to-white p-3.5 shadow-[0_1px_2px_rgba(0,0,0,0.04)] active:bg-orange-50 lg:hidden"
        >
          <div className="min-w-0">
            <div className="flex items-center gap-2">
              <StatusBadge status="live" />
              <span className="text-[11px] font-medium text-neutral-500">
                {livePreview.race.city} · {livePreview.race.distances[0]?.label}
              </span>
            </div>
            <div className="mt-1 truncate text-sm font-extrabold text-neutral-900">
              {livePreview.race.name}
            </div>
            {livePreview.standings[0] && (
              <div className="mt-0.5 truncate text-xs text-neutral-600">
                Leader:{' '}
                <span className="font-semibold text-neutral-900">
                  {livePreview.standings[0].runnerName}
                </span>{' '}
                ·{' '}
                <span className="font-mono-time">{livePreview.standings[0].elapsedFormatted}</span>
              </div>
            )}
          </div>
          <span className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-neutral-900 text-white">
            <Radio className="h-4 w-4 text-[#FC4C02]" />
          </span>
        </Link>
      )}

      {/* Main Race Calendar Layout */}
      <div className="grid gap-6 lg:grid-cols-12">
        {/* Main Column */}
        <div className={`space-y-4 ${livePreview ? 'lg:col-span-8' : 'lg:col-span-12'}`}>
          {/* Status Tabs + Search & Filters Card */}
          <div className="overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
            <div className="flex flex-col gap-2.5 border-b border-neutral-200 px-3.5 pt-2 sm:flex-row sm:items-center sm:justify-between sm:px-4">
              <div className="no-scrollbar flex flex-nowrap items-center gap-4 overflow-x-auto sm:gap-5">
                {STATUS_TABS.map((tab) => {
                  const count =
                    tab.key === 'completed'
                      ? completedRaces.length
                      : tab.key === 'upcoming'
                        ? upcomingRaces.length
                        : liveRaces.length;
                  const active = statusFilter === tab.key;
                  return (
                    <button
                      key={tab.key}
                      type="button"
                      onClick={() => handleTabChange(tab.key)}
                      className={`inline-flex shrink-0 items-center gap-1.5 border-b-2 pb-2.5 pt-1.5 text-sm font-bold transition ${
                        active
                          ? 'border-[#FC4C02] text-neutral-900'
                          : 'border-transparent text-neutral-500 hover:text-neutral-800'
                      }`}
                    >
                      {tab.key === 'live' && (
                        <span className="h-1.5 w-1.5 animate-pulse rounded-full bg-[#DC2626]" />
                      )}
                      {tab.label}
                      <span className="rounded-full bg-neutral-100 px-1.5 py-0.5 font-mono-time text-[10px] font-semibold text-neutral-600">
                        {count}
                      </span>
                    </button>
                  );
                })}
              </div>

              <div className="relative pb-2.5 sm:w-56 sm:pb-1.5">
                <Search className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-neutral-400" />
                <input
                  type="text"
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  placeholder="Filter by race or city..."
                  className="w-full rounded-xl border border-neutral-200 bg-[#F5F6F8] py-2 pl-8 pr-3 text-xs text-neutral-900 placeholder-neutral-400 outline-none focus:border-[#FC4C02] focus:bg-white sm:rounded-lg sm:py-1.5"
                />
              </div>
            </div>

            {/* City & Surface Quick Filter Strip */}
            <div className="flex flex-col gap-2 bg-neutral-50/70 px-3.5 py-2.5 sm:flex-row sm:items-center sm:justify-between sm:px-4">
              <div className="no-scrollbar flex flex-nowrap items-center gap-1.5 overflow-x-auto pb-0.5 sm:pb-0">
                {CITY_PILLS.map((city) => (
                  <button
                    key={city}
                    type="button"
                    onClick={() => setCityFilter(city)}
                    className={`shrink-0 rounded-full px-3 py-1 text-xs font-semibold transition ${
                      cityFilter === city
                        ? 'bg-neutral-900 text-white'
                        : 'bg-white text-neutral-600 ring-1 ring-neutral-200 hover:text-neutral-900'
                    }`}
                  >
                    {city}
                  </button>
                ))}
              </div>

              <div className="no-scrollbar flex flex-nowrap items-center gap-1 overflow-x-auto rounded-lg bg-neutral-200/60 p-0.5 sm:shrink-0">
                {SURFACE_FILTERS.map((sf) => (
                  <button
                    key={sf.key}
                    type="button"
                    onClick={() => setSurfaceFilter(sf.key)}
                    className={`inline-flex shrink-0 items-center gap-1.5 rounded-md px-2.5 py-1 text-center text-xs font-semibold transition ${
                      surfaceFilter === sf.key
                        ? sf.activeClass
                        : 'text-neutral-600 hover:text-neutral-900'
                    }`}
                  >
                    {sf.dotColor && <span className={`h-2 w-2 rounded-full ${sf.dotColor}`} />}
                    {sf.label}
                  </button>
                ))}
              </div>
            </div>

            {statusFilter === 'completed' && (
              <div className="no-scrollbar flex flex-nowrap items-center gap-1.5 overflow-x-auto border-t border-neutral-200/70 bg-neutral-50/40 px-3.5 py-2 sm:px-4">
                <span className="shrink-0 text-[11px] font-semibold uppercase tracking-wider text-neutral-400">
                  Year
                </span>
                {YEAR_PILLS.map((yr) => (
                  <button
                    key={yr}
                    type="button"
                    onClick={() => setYearFilter(yr)}
                    className={`shrink-0 rounded-full px-2.5 py-0.5 font-mono-time text-xs font-semibold transition ${
                      yearFilter === yr
                        ? 'bg-[#FC4C02] text-white'
                        : 'bg-white text-neutral-600 ring-1 ring-neutral-200 hover:text-neutral-900'
                    }`}
                  >
                    {yr === 'All' ? 'All years' : yr}
                  </button>
                ))}
              </div>
            )}
          </div>

          {/* Match / Race List */}
          {loading ? (
            <div className="space-y-3">
              <LoadingNotice
                title="Loading Bulgarian races..."
                subtitle="Fetching upcoming events and official results."
              />
              <div className="divide-y divide-neutral-100 overflow-hidden rounded-2xl border border-neutral-200 bg-white">
                {[1, 2, 3, 4, 5].map((n) => (
                  <div
                    key={n}
                    className="flex animate-pulse items-center justify-between gap-3 px-4 py-3.5"
                  >
                    <div className="flex items-center gap-3.5">
                      <div className="h-10 w-11 rounded-xl bg-neutral-100" />
                      <div className="space-y-2">
                        <div className="h-3.5 w-44 rounded bg-neutral-200 sm:w-64" />
                        <div className="h-2.5 w-28 rounded bg-neutral-100 sm:w-40" />
                      </div>
                    </div>
                    <div className="hidden h-6 w-20 rounded-lg bg-neutral-100 sm:block" />
                  </div>
                ))}
              </div>
            </div>
          ) : activeTabRaces.length === 0 ? (
            <div className="rounded-2xl border border-neutral-200 bg-white p-10 text-center text-sm text-neutral-500">
              No races match these filters.
            </div>
          ) : (
            <div className="space-y-5">
              <RaceGroup
                title={activeTabTitle}
                races={activeTabRaces}
                groupedBySeries={statusFilter === 'completed' && yearFilter === 'All'}
              />
            </div>
          )}
        </div>

        {/* Right Sidebar (only shown when a real race is live) */}
        {livePreview && (
          <aside className="hidden space-y-4 lg:col-span-4 lg:block">
            <div className="rounded-2xl border border-neutral-200 bg-white p-5 shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
              <div className="flex items-center justify-between">
                <StatusBadge status="live" />
                <span className="text-xs font-medium text-neutral-500">
                  {livePreview.race.city} · {livePreview.race.distances[0]?.label}
                </span>
              </div>
              <h2 className="mt-2.5 text-base font-extrabold text-neutral-900">
                {livePreview.race.name}
              </h2>

              {livePreview.standings.length > 0 && (
                <div className="mt-4 space-y-3">
                  {livePreview.standings.slice(0, 3).map((leader) => {
                    const pct = Math.min(
                      100,
                      Math.round((leader.lastCheckpointKm / spotlightTotalKm) * 100)
                    );
                    return (
                      <div key={`${leader.bibNumber}-${leader.liveRank}`} className="space-y-1">
                        <div className="flex items-center justify-between text-xs">
                          <span className="flex items-center gap-1.5 font-bold text-neutral-900">
                            <span className="w-4 font-mono-time text-neutral-400">
                              {leader.liveRank}.
                            </span>
                            <span className="truncate">{leader.runnerName}</span>
                          </span>
                          <span className="font-mono-time font-semibold text-neutral-700">
                            {leader.elapsedFormatted}
                          </span>
                        </div>
                        <div className="flex items-center justify-between text-[11px] text-neutral-500">
                          <span>{leader.lastCheckpointName}</span>
                          <span className="font-mono-time">
                            {leader.lastCheckpointKm} / {spotlightTotalKm} km
                          </span>
                        </div>
                        <div className="h-1.5 w-full overflow-hidden rounded-full bg-neutral-100">
                          <div
                            className="h-full rounded-full bg-[#FC4C02]"
                            style={{ width: `${pct}%` }}
                          />
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}

              <Link
                to={`/races/${livePreview.race.slug}`}
                className="mt-4 inline-flex w-full items-center justify-center gap-1.5 rounded-xl bg-neutral-900 px-3.5 py-2.5 text-xs font-bold text-white transition hover:bg-neutral-800"
              >
                <Radio className="h-3.5 w-3.5 text-[#FC4C02]" />
                Open live tracker
                <ArrowRight className="h-3.5 w-3.5" />
              </Link>
            </div>
          </aside>
        )}
      </div>

      {canManageRaces && showCreateModal && (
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

function RaceGroup({
  title,
  races,
  groupedBySeries = false,
}: {
  title: string;
  races: RaceSummary[];
  groupedBySeries?: boolean;
}) {
  return (
    <section className="space-y-2">
      <div className="flex items-center justify-between px-1">
        <h2 className="text-[11px] font-bold uppercase tracking-wider text-neutral-500">
          {title}
        </h2>
        <span className="font-mono-time text-[11px] font-semibold text-neutral-400">
          {races.length}
        </span>
      </div>
      <div className="divide-y divide-neutral-100 overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
        {races.map((race) => {
          const { day, month } = formatCompactDate(race.startDate);
          const barColor =
            race.status === 'live'
              ? 'bg-[#DC2626]'
              : race.surface === 'trail'
                ? 'bg-[#B45309]'
                : race.surface === 'cross_country'
                  ? 'bg-emerald-600'
                  : race.surface === 'track'
                    ? 'bg-indigo-600'
                    : 'bg-sky-600';
          const surfaceTextClass =
            race.surface === 'trail'
              ? 'text-[#B45309]'
              : race.surface === 'cross_country'
                ? 'text-emerald-700'
                : race.surface === 'track'
                  ? 'text-indigo-700'
                  : 'text-sky-700';
          const displayTitle =
            groupedBySeries && race.editionsCount > 1 && race.seriesName
              ? race.seriesName
              : race.name;

          return (
            <Link
              key={race.id}
              to={`/races/${race.slug}`}
              className="group relative flex items-center justify-between gap-2.5 px-3.5 py-3.5 pl-4 transition hover:bg-neutral-50 active:bg-neutral-100 sm:gap-3 sm:px-4 sm:pl-5"
            >
              <span className={`absolute inset-y-2.5 left-1.5 w-1 rounded-full ${barColor}`} />

              <div className="flex min-w-0 items-center gap-3 sm:gap-4">
                <div className="w-11 shrink-0 rounded-xl border border-neutral-100 bg-neutral-50 py-1.5 text-center sm:w-12 sm:border-transparent sm:bg-transparent sm:py-0">
                  <div className="font-mono-time text-sm font-extrabold leading-none text-neutral-900">
                    {day}
                  </div>
                  <div className="mt-1 text-[10px] font-bold uppercase tracking-wide text-neutral-400">
                    {month}
                  </div>
                </div>

                <div className="min-w-0">
                  <div className="flex flex-wrap items-center gap-1.5 sm:flex-nowrap sm:gap-2">
                    <span className="line-clamp-2 text-sm font-bold leading-snug text-neutral-900 transition group-hover:text-[#FC4C02]">
                      {displayTitle}
                    </span>
                    {race.status === 'live' && <StatusBadge status="live" />}
                  </div>
                  <div className="mt-1 flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-neutral-500">
                    <span className="inline-flex items-center gap-1">
                      <MapPin className="h-3 w-3 text-neutral-400" />
                      {race.city}
                    </span>
                    <span>·</span>
                    <span className={`font-semibold ${surfaceTextClass}`}>{race.surfaceBadge}</span>
                    <span className="rounded bg-neutral-100 px-1.5 py-0.5 font-mono-time text-[11px] font-semibold text-neutral-700 sm:hidden">
                      {formatDistancesSummary(race)}
                    </span>
                    {race.organizerName && (
                      <>
                        <span className="hidden sm:inline">·</span>
                        <span className="hidden truncate sm:inline">{race.organizerName}</span>
                      </>
                    )}
                  </div>
                </div>
              </div>

              <div className="flex shrink-0 items-center gap-2 sm:gap-3">
                <span className="hidden rounded-lg bg-neutral-100 px-2.5 py-1 font-mono-time text-xs font-semibold text-neutral-700 sm:inline-block">
                  {formatDistancesSummary(race)}
                </span>
                <ChevronRight className="h-4 w-4 text-neutral-300 transition group-hover:translate-x-0.5 group-hover:text-neutral-600" />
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
  const [surface, setSurface] = useState<RaceSurfaceType>('road');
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
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-neutral-950/40 p-4 backdrop-blur-[2px]">
      <div className="w-full max-w-lg rounded-2xl border border-neutral-200 bg-white p-6 shadow-xl">
        <div className="flex items-center justify-between">
          <h2 className="text-lg font-extrabold text-neutral-900">Add Bulgarian Race</h2>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg p-1.5 text-neutral-400 hover:bg-neutral-100 hover:text-neutral-700"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="mt-4 space-y-3.5">
          {error && (
            <p className="rounded-xl border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-700">
              {error}
            </p>
          )}
          <div>
            <label className="text-xs font-semibold text-neutral-700">Race name</label>
            <input
              required
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="Race name"
              className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
            />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-semibold text-neutral-700">City</label>
              <input
                required
                value={city}
                onChange={(e) => setCity(e.target.value)}
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-neutral-700">Start date &amp; time</label>
              <input
                type="datetime-local"
                required
                value={startDate}
                onChange={(e) => setStartDate(e.target.value)}
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-semibold text-neutral-700">Surface</label>
              <select
                value={surface}
                onChange={(e) => setSurface(e.target.value as RaceSurfaceType)}
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              >
                <option value="road">Road</option>
                <option value="trail">Trail</option>
                <option value="track">Track</option>
                <option value="cross_country">Cross Country</option>
              </select>
            </div>
            <div>
              <label className="text-xs font-semibold text-neutral-700">Status</label>
              <select
                value={status}
                onChange={(e) => setStatus(e.target.value as 'upcoming' | 'live' | 'completed')}
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              >
                <option value="upcoming">Upcoming</option>
                <option value="live">Live</option>
                <option value="completed">Completed</option>
              </select>
            </div>
          </div>

          <div className="grid grid-cols-3 gap-3">
            <div>
              <label className="text-xs font-semibold text-neutral-700">Distance label</label>
              <input
                required
                value={distanceLabel}
                onChange={(e) => setDistanceLabel(e.target.value)}
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-neutral-700">Distance (km)</label>
              <input
                type="number"
                step="0.1"
                required
                value={distanceKm}
                onChange={(e) => setDistanceKm(e.target.value)}
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-neutral-700">Elevation (m)</label>
              <input
                type="number"
                required
                value={elevationGainM}
                onChange={(e) => setElevationGainM(e.target.value)}
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
          </div>

          <div>
            <label className="text-xs font-semibold text-neutral-700">Organizer (optional)</label>
            <input
              value={organizerName}
              onChange={(e) => setOrganizerName(e.target.value)}
              placeholder="Organizer name"
              className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
            />
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={onClose}
              className="rounded-xl px-4 py-2 text-sm font-semibold text-neutral-600 hover:bg-neutral-100"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="rounded-xl bg-[#FC4C02] px-4 py-2 text-sm font-bold text-white hover:bg-[#E04300] disabled:opacity-60"
            >
              {submitting ? 'Saving...' : 'Create race'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
