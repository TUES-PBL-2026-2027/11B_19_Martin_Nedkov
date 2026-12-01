import {
  ArrowRight,
  Calendar,
  ChevronRight,
  MapPin,
  Radio,
  RotateCcw,
  Search,
  Trophy,
  Users,
  X,
} from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api/client';
import { LoadingNotice } from '../components/LoadingNotice';
import { StatusBadge, SurfaceBadge } from '../components/StatusBadge';
import type { HomeOverview, RaceSummary, RunnerSummary } from '../types/api';
import { readCache, writeCache } from '../utils/apiCache';
import { usePageMeta } from '../utils/seo';

function formatCompactDate(isoDate: string) {
  const date = new Date(isoDate);
  return {
    day: date.toLocaleDateString('en-GB', { day: '2-digit' }),
    month: date.toLocaleDateString('en-GB', { month: 'short' }),
    year: String(date.getFullYear()),
  };
}

function surfaceBarColor(surface: string, status?: string): string {
  if (status === 'live') return 'bg-[#DC2626]';
  if (surface === 'trail') return 'bg-[#B45309]';
  if (surface === 'cross_country') return 'bg-emerald-600';
  if (surface === 'track') return 'bg-indigo-600';
  return 'bg-sky-600';
}

export function HomePage() {
  usePageMeta({
    title: 'RunHub Bulgaria — Official Running Results, Athlete Profiles & Rankings',
    description:
      'Search official Bulgarian running race results, athlete profiles, all-time distance rankings, and upcoming starts.',
    canonicalPath: '/',
  });

  const navigate = useNavigate();
  const initialCached = readCache<HomeOverview>('home:overview', 1000 * 60 * 60 * 6, true);
  const [overview, setOverview] = useState<HomeOverview | null>(initialCached);
  const [loading, setLoading] = useState(!initialCached);
  const [error, setError] = useState<string | null>(null);
  const [reloadTick, setReloadTick] = useState(0);

  const [query, setQuery] = useState('');
  const [searching, setSearching] = useState(false);
  const [openDropdown, setOpenDropdown] = useState(false);
  const [runnerHits, setRunnerHits] = useState<RunnerSummary[]>([]);
  const [raceHits, setRaceHits] = useState<RaceSummary[]>([]);
  const searchRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    let active = true;
    const loadOverview = async () => {
      if (!overview) {
        setLoading(true);
      }
      setError(null);
      try {
        const data = await api.getHomeOverview();
        if (active) {
          setOverview(data);
          writeCache('home:overview', data, true);
          setError(null);
        }
      } catch (err) {
        if (active && !initialCached) {
          setError(err instanceof Error ? err.message : 'Could not load overview');
        }
      } finally {
        if (active) {
          setLoading(false);
        }
      }
    };
    void loadOverview();
    return () => {
      active = false;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [reloadTick]);

  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (!searchRef.current?.contains(e.target as Node)) {
        setOpenDropdown(false);
      }
    };
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setOpenDropdown(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, []);

  useEffect(() => {
    const trimmed = query.trim();
    if (trimmed.length < 2) {
      setRunnerHits([]);
      setRaceHits([]);
      setSearching(false);
      return;
    }

    setSearching(true);
    const timer = setTimeout(async () => {
      try {
        const [runners, races] = await Promise.all([
          api.searchRunners(trimmed),
          api.listRaces({ q: trimmed }),
        ]);
        setRunnerHits(runners.slice(0, 6));
        setRaceHits(races.slice(0, 4));
        setOpenDropdown(true);
      } catch {
        setRunnerHits([]);
        setRaceHits([]);
      } finally {
        setSearching(false);
      }
    }, 180);

    return () => clearTimeout(timer);
  }, [query]);

  const handleSelectHit = (to: string) => {
    setOpenDropdown(false);
    setQuery('');
    navigate(to);
  };

  return (
    <div className="space-y-6">
      {/* Compact Search & Stats Hub Card */}
      <section className="rounded-2xl border border-neutral-200 bg-white p-4 shadow-[0_1px_2px_rgba(0,0,0,0.04)] sm:p-6">
        <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
          <h1 className="text-xl font-extrabold tracking-tight text-neutral-900 sm:text-2xl">
            Official Running Results & Athlete Hub
          </h1>

          {overview && (
            <div className="no-scrollbar flex flex-nowrap items-center gap-2 overflow-x-auto">
              <span className="inline-flex shrink-0 items-center gap-1 rounded-full bg-neutral-100 px-2.5 py-1 text-[11px] font-semibold text-neutral-700">
                <span className="font-mono-time font-bold text-neutral-900">
                  {overview.totalResults.toLocaleString()}
                </span>
                results
              </span>
              <span className="inline-flex shrink-0 items-center gap-1 rounded-full bg-neutral-100 px-2.5 py-1 text-[11px] font-semibold text-neutral-700">
                <span className="font-mono-time font-bold text-neutral-900">
                  {overview.totalRunners.toLocaleString()}
                </span>
                runners
              </span>
              <span className="inline-flex shrink-0 items-center gap-1 rounded-full bg-neutral-100 px-2.5 py-1 text-[11px] font-semibold text-neutral-700">
                <span className="font-mono-time font-bold text-neutral-900">
                  {overview.totalRaces.toLocaleString()}
                </span>
                races
              </span>
            </div>
          )}
        </div>

        {/* Hero Instant Search */}
        <div ref={searchRef} className="relative mt-4">
          <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-neutral-400" />
          <input
            type="text"
            value={query}
            onFocus={() => {
              if (query.trim().length >= 2) setOpenDropdown(true);
            }}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search runner name, club, or race..."
            className="w-full rounded-xl border border-neutral-200 bg-[#F5F6F8] py-3 pl-10 pr-10 text-sm text-neutral-900 placeholder-neutral-400 outline-none transition focus:border-[#FC4C02] focus:bg-white"
          />
          {query && (
            <button
              type="button"
              onClick={() => {
                setQuery('');
                setOpenDropdown(false);
              }}
              aria-label="Clear search"
              className="absolute right-3 top-1/2 -translate-y-1/2 text-neutral-400 hover:text-neutral-700"
            >
              <X className="h-4 w-4" />
            </button>
          )}

          {openDropdown && query.trim().length >= 2 && (
            <div className="absolute inset-x-0 top-full z-40 mt-2 overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-xl">
              {searching ? (
                <div className="px-4 py-3 text-xs text-neutral-500">Searching...</div>
              ) : runnerHits.length === 0 && raceHits.length === 0 ? (
                <div className="px-4 py-3 text-xs text-neutral-500">
                  No runners or races matching &ldquo;{query.trim()}&rdquo;
                </div>
              ) : (
                <div className="max-h-[60vh] divide-y divide-neutral-100 overflow-y-auto">
                  {runnerHits.length > 0 && (
                    <div className="py-1.5">
                      <div className="px-3.5 py-1 text-[10px] font-bold uppercase tracking-wider text-neutral-400">
                        Runners
                      </div>
                      {runnerHits.map((runner) => (
                        <button
                          key={runner.id}
                          type="button"
                          onClick={() => handleSelectHit(`/runners/${runner.slug}`)}
                          className="flex w-full items-center justify-between px-3.5 py-2.5 text-left text-sm transition hover:bg-neutral-50"
                        >
                          <span className="truncate font-semibold text-neutral-900">
                            {runner.displayName}
                          </span>
                          <span className="ml-2 shrink-0 text-xs text-neutral-500">
                            {runner.club ?? runner.city ?? `${runner.racesCount} races`}
                          </span>
                        </button>
                      ))}
                    </div>
                  )}

                  {raceHits.length > 0 && (
                    <div className="py-1.5">
                      <div className="px-3.5 py-1 text-[10px] font-bold uppercase tracking-wider text-neutral-400">
                        Races
                      </div>
                      {raceHits.map((race) => (
                        <button
                          key={race.id}
                          type="button"
                          onClick={() => handleSelectHit(`/races/${race.slug}`)}
                          className="flex w-full items-center justify-between px-3.5 py-2.5 text-left text-sm transition hover:bg-neutral-50"
                        >
                          <span className="truncate font-semibold text-neutral-900">
                            {race.name}
                          </span>
                          <span className="ml-2 shrink-0 text-xs text-neutral-500">
                            {race.city}
                          </span>
                        </button>
                      ))}
                    </div>
                  )}
                </div>
              )}
            </div>
          )}
        </div>

        {/* Quick Navigation Strip */}
        <div className="no-scrollbar mt-4 flex flex-nowrap items-center gap-2 overflow-x-auto">
          <Link
            to="/races"
            className="inline-flex shrink-0 items-center gap-1.5 rounded-xl bg-neutral-900 px-3.5 py-2 text-xs font-bold text-white transition hover:bg-neutral-800"
          >
            <Calendar className="h-3.5 w-3.5 text-[#FC4C02]" />
            Official Results
          </Link>
          <Link
            to="/rankings"
            className="inline-flex shrink-0 items-center gap-1.5 rounded-xl border border-neutral-200 bg-white px-3.5 py-2 text-xs font-bold text-neutral-800 transition hover:border-neutral-300 hover:bg-neutral-50"
          >
            <Trophy className="h-3.5 w-3.5 text-[#FC4C02]" />
            All-Time Rankings
          </Link>
          <Link
            to="/runners"
            className="inline-flex shrink-0 items-center gap-1.5 rounded-xl border border-neutral-200 bg-white px-3.5 py-2 text-xs font-bold text-neutral-800 transition hover:border-neutral-300 hover:bg-neutral-50"
          >
            <Users className="h-3.5 w-3.5 text-[#FC4C02]" />
            Runners Directory
          </Link>
          <Link
            to="/races?tab=upcoming"
            className="inline-flex shrink-0 items-center gap-1.5 rounded-xl border border-neutral-200 bg-white px-3.5 py-2 text-xs font-bold text-neutral-600 transition hover:border-neutral-300 hover:text-neutral-900"
          >
            Upcoming Starts
            <ArrowRight className="h-3 w-3" />
          </Link>
        </div>
      </section>

      {error && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
          <span>{error}</span>
          <button
            type="button"
            onClick={() => setReloadTick((t) => t + 1)}
            className="inline-flex items-center gap-1.5 rounded-lg border border-red-200 bg-white px-3 py-1 text-xs font-bold text-red-700 transition hover:bg-neutral-50"
          >
            <RotateCcw className="h-3.5 w-3.5" />
            Retry
          </button>
        </div>
      )}

      {/* Live Race Banner (only when a race is live) */}
      {overview && overview.liveRaces.length > 0 && (
        <Link
          to={`/races/${overview.liveRaces[0].slug}`}
          className="flex items-center justify-between gap-3 rounded-2xl border border-orange-200 bg-gradient-to-r from-orange-50 via-white to-white p-4 shadow-[0_1px_2px_rgba(0,0,0,0.04)] transition hover:border-orange-300"
        >
          <div className="min-w-0">
            <div className="flex items-center gap-2">
              <StatusBadge status="live" />
              <span className="text-xs font-medium text-neutral-500">
                {overview.liveRaces[0].city}
              </span>
            </div>
            <div className="mt-1 truncate text-base font-extrabold text-neutral-900">
              {overview.liveRaces[0].name}
            </div>
          </div>
          <span className="inline-flex shrink-0 items-center gap-1.5 rounded-xl bg-neutral-900 px-3 py-2 text-xs font-bold text-white">
            <Radio className="h-3.5 w-3.5 text-[#FC4C02]" />
            Live tracker
          </span>
        </Link>
      )}

      {loading && !overview ? (
        <LoadingNotice
          title="Loading latest Bulgarian results..."
          subtitle="Fetching recent finishers, podiums, and distance leaders."
        />
      ) : overview ? (
        <div className="grid gap-6 lg:grid-cols-12">
          {/* Left Main Column: Latest Official Results Scoreboard */}
          <div className="space-y-3 lg:col-span-8">
            <div className="flex items-center justify-between px-1">
              <h2 className="text-[11px] font-bold uppercase tracking-wider text-neutral-500">
                Latest Official Results
              </h2>
              <Link
                to="/races"
                className="inline-flex items-center gap-1 text-xs font-bold text-[#FC4C02] hover:text-[#E04300]"
              >
                All results
                <ArrowRight className="h-3.5 w-3.5" />
              </Link>
            </div>

            {overview.recentResults.length === 0 ? (
              <div className="rounded-2xl border border-neutral-200 bg-white p-8 text-center shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
                <p className="text-sm font-semibold text-neutral-700">
                  No recent finished races are highlighted yet.
                </p>
                <p className="mt-1 text-xs text-neutral-500">
                  Browse the full Bulgarian race calendar and official results archive.
                </p>
                <Link
                  to="/races"
                  className="mt-4 inline-flex items-center gap-1.5 rounded-xl bg-[#FC4C02] px-4 py-2 text-xs font-bold text-white transition hover:bg-[#E04300]"
                >
                  Explore All Races
                  <ArrowRight className="h-3.5 w-3.5" />
                </Link>
              </div>
            ) : (
            <div className="divide-y divide-neutral-100 overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
              {overview.recentResults.map((race) => {
                const { day, month, year } = formatCompactDate(race.startDate);
                return (
                  <div
                    key={race.slug}
                    className="relative px-4 py-3.5 pl-5 transition hover:bg-neutral-50/70"
                  >
                    <span
                      className={`absolute inset-y-3 left-1.5 w-1 rounded-full ${surfaceBarColor(race.surface)}`}
                    />

                    <div className="flex items-start justify-between gap-3">
                      <div className="flex min-w-0 items-start gap-3">
                        <div className="w-11 shrink-0 rounded-xl border border-neutral-100 bg-neutral-50 py-1.5 text-center">
                          <div className="font-mono-time text-sm font-extrabold leading-none text-neutral-900">
                            {day}
                          </div>
                          <div className="mt-1 text-[10px] font-bold uppercase tracking-wide text-neutral-400">
                            {month}
                          </div>
                        </div>

                        <div className="min-w-0">
                          <Link
                            to={`/races/${race.slug}`}
                            className="line-clamp-2 text-sm font-bold leading-snug text-neutral-900 transition hover:text-[#FC4C02] sm:text-[15px]"
                          >
                            {race.name}
                          </Link>

                          <div className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-neutral-500">
                            <span className="inline-flex items-center gap-1">
                              <MapPin className="h-3 w-3 text-neutral-400" />
                              {race.city}
                            </span>
                            <span>·</span>
                            <span>{year}</span>
                            <SurfaceBadge surface={race.surface} label={race.surfaceBadge} />
                            {race.primaryDistanceLabel && (
                              <span className="rounded bg-neutral-100 px-1.5 py-0.5 font-mono-time text-[11px] font-semibold text-neutral-700">
                                {race.primaryDistanceLabel}
                              </span>
                            )}
                            <span className="font-mono-time text-[11px] font-medium text-neutral-500">
                              {race.finishersCount.toLocaleString()} finishers
                            </span>
                          </div>
                        </div>
                      </div>

                      <Link
                        to={`/races/${race.slug}`}
                        aria-label={`View ${race.name} results`}
                        className="mt-1 shrink-0 rounded-lg p-1 text-neutral-300 transition hover:bg-neutral-100 hover:text-neutral-700"
                      >
                        <ChevronRight className="h-4 w-4" />
                      </Link>
                    </div>

                    {(race.menWinnerName || race.womenWinnerName) && (
                      <div className="mt-2.5 flex flex-wrap gap-2 pl-14">
                        {race.menWinnerName && (
                          <div className="inline-flex items-center gap-1.5 rounded-lg border border-neutral-200/80 bg-neutral-50 px-2.5 py-1 text-xs">
                            <span className="text-[10px] font-bold uppercase text-neutral-400">
                              M #1
                            </span>
                            {race.menWinnerSlug ? (
                              <Link
                                to={`/runners/${race.menWinnerSlug}`}
                                className="max-w-[160px] truncate font-semibold text-neutral-900 hover:text-[#FC4C02]"
                              >
                                {race.menWinnerName}
                              </Link>
                            ) : (
                              <span className="max-w-[160px] truncate font-semibold text-neutral-900">
                                {race.menWinnerName}
                              </span>
                            )}
                            {race.menWinnerTime && (
                              <span className="font-mono-time font-bold text-[#FC4C02]">
                                {race.menWinnerTime}
                              </span>
                            )}
                          </div>
                        )}

                        {race.womenWinnerName && (
                          <div className="inline-flex items-center gap-1.5 rounded-lg border border-neutral-200/80 bg-neutral-50 px-2.5 py-1 text-xs">
                            <span className="text-[10px] font-bold uppercase text-neutral-400">
                              W #1
                            </span>
                            {race.womenWinnerSlug ? (
                              <Link
                                to={`/runners/${race.womenWinnerSlug}`}
                                className="max-w-[160px] truncate font-semibold text-neutral-900 hover:text-[#FC4C02]"
                              >
                                {race.womenWinnerName}
                              </Link>
                            ) : (
                              <span className="max-w-[160px] truncate font-semibold text-neutral-900">
                                {race.womenWinnerName}
                              </span>
                            )}
                            {race.womenWinnerTime && (
                              <span className="font-mono-time font-bold text-[#FC4C02]">
                                {race.womenWinnerTime}
                              </span>
                            )}
                          </div>
                        )}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
            )}
          </div>

          {/* Right Rail: All-Time Leaders & Upcoming Starts */}
          <aside className="space-y-6 lg:col-span-4">
            {/* All-Time Leaders Card */}
            <section className="space-y-3">
              <div className="flex items-center justify-between px-1">
                <h2 className="text-[11px] font-bold uppercase tracking-wider text-neutral-500">
                  All-Time Leaders
                </h2>
                <Link
                  to="/rankings"
                  className="inline-flex items-center gap-1 text-xs font-bold text-[#FC4C02] hover:text-[#E04300]"
                >
                  Full rankings
                  <ArrowRight className="h-3.5 w-3.5" />
                </Link>
              </div>

              <div className="divide-y divide-neutral-100 overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
                {overview.recordHighlights.map((item) => (
                  <div key={item.categoryKey} className="p-3.5">
                    <div className="flex items-center justify-between">
                      <Link
                        to={`/rankings?category=${item.categoryKey}`}
                        className="inline-flex items-center gap-1.5 text-xs font-extrabold uppercase tracking-wide text-neutral-900 hover:text-[#FC4C02]"
                      >
                        <Trophy className="h-3.5 w-3.5 text-[#FC4C02]" />
                        {item.categoryLabel}
                      </Link>
                      <Link
                        to={`/rankings?category=${item.categoryKey}`}
                        className="text-[11px] font-semibold text-neutral-400 hover:text-neutral-700"
                      >
                        Top 50 →
                      </Link>
                    </div>

                    <div className="mt-2 space-y-1.5">
                      {!item.menRunnerName && !item.womenRunnerName && (
                        <div className="text-xs text-neutral-400">
                          No official mark recorded yet
                        </div>
                      )}
                      {item.menRunnerName && (
                        <div className="flex items-center justify-between gap-2 text-xs">
                          <div className="flex min-w-0 items-center gap-1.5">
                            <span className="w-4 shrink-0 text-[10px] font-bold text-neutral-400">
                              M
                            </span>
                            {item.menRunnerSlug ? (
                              <Link
                                to={`/runners/${item.menRunnerSlug}`}
                                className="truncate font-semibold text-neutral-900 hover:text-[#FC4C02]"
                              >
                                {item.menRunnerName}
                              </Link>
                            ) : (
                              <span className="truncate font-semibold text-neutral-900">
                                {item.menRunnerName}
                              </span>
                            )}
                          </div>
                          <span className="shrink-0 font-mono-time font-bold text-neutral-900">
                            {item.menTimeFormatted}
                          </span>
                        </div>
                      )}

                      {item.womenRunnerName && (
                        <div className="flex items-center justify-between gap-2 text-xs">
                          <div className="flex min-w-0 items-center gap-1.5">
                            <span className="w-4 shrink-0 text-[10px] font-bold text-neutral-400">
                              W
                            </span>
                            {item.womenRunnerSlug ? (
                              <Link
                                to={`/runners/${item.womenRunnerSlug}`}
                                className="truncate font-semibold text-neutral-900 hover:text-[#FC4C02]"
                              >
                                {item.womenRunnerName}
                              </Link>
                            ) : (
                              <span className="truncate font-semibold text-neutral-900">
                                {item.womenRunnerName}
                              </span>
                            )}
                          </div>
                          <span className="shrink-0 font-mono-time font-bold text-neutral-900">
                            {item.womenTimeFormatted}
                          </span>
                        </div>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            </section>

            {/* Next Up Compact Upcoming Starts */}
            {overview.upcomingRaces.length > 0 && (
              <section className="space-y-3">
                <div className="flex items-center justify-between px-1">
                  <h2 className="text-[11px] font-bold uppercase tracking-wider text-neutral-500">
                    Next Up
                  </h2>
                  <Link
                    to="/races?tab=upcoming"
                    className="inline-flex items-center gap-1 text-xs font-bold text-[#FC4C02] hover:text-[#E04300]"
                  >
                    Upcoming schedule
                    <ArrowRight className="h-3.5 w-3.5" />
                  </Link>
                </div>

                <div className="divide-y divide-neutral-100 overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
                  {overview.upcomingRaces.map((race) => {
                    const { day, month } = formatCompactDate(race.startDate);
                    return (
                      <Link
                        key={race.id}
                        to={`/races/${race.slug}`}
                        className="group flex items-center justify-between gap-3 px-3.5 py-3 transition hover:bg-neutral-50"
                      >
                        <div className="flex min-w-0 items-center gap-3">
                          <div className="w-10 shrink-0 rounded-lg bg-neutral-100 py-1 text-center">
                            <div className="font-mono-time text-xs font-extrabold leading-none text-neutral-900">
                              {day}
                            </div>
                            <div className="mt-0.5 text-[9px] font-bold uppercase text-neutral-500">
                              {month}
                            </div>
                          </div>
                          <div className="min-w-0">
                            <div className="truncate text-xs font-bold text-neutral-900 group-hover:text-[#FC4C02]">
                              {race.name}
                            </div>
                            <div className="mt-0.5 flex items-center gap-1.5 text-[11px] text-neutral-500">
                              <span>{race.city}</span>
                              <span>·</span>
                              <span>{race.surfaceBadge}</span>
                            </div>
                          </div>
                        </div>
                        <ChevronRight className="h-4 w-4 shrink-0 text-neutral-300 group-hover:text-neutral-600" />
                      </Link>
                    );
                  })}
                </div>
              </section>
            )}
          </aside>
        </div>
      ) : null}
    </div>
  );
}
