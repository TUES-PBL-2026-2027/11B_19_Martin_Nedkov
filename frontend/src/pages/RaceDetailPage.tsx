import {
  ArrowLeft,
  Calendar,
  ChevronLeft,
  ChevronRight,
  ExternalLink,
  Flag,
  Loader2,
  MapPin,
  Medal,
  Mountain,
  Radio,
  Search,
  Share2,
  Trophy,
} from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../api/client';
import { LoadingNotice } from '../components/LoadingNotice';
import { StatusBadge, SurfaceBadge } from '../components/StatusBadge';
import { StoryShareModal } from '../components/StoryShareModal';
import { useAuth } from '../context/AuthContext';
import type { LeaderboardEntry, LiveStanding, RaceDetail } from '../types/api';
import { readCache, writeCache } from '../utils/apiCache';
import { usePageMeta } from '../utils/seo';
import type { StoryCardPayload } from '../utils/storyCardRenderer';

const PAGE_SIZE = 50;

function formatGapMs(gapMs: number): string {
  if (gapMs <= 0) return '—';
  const totalSec = Math.floor(gapMs / 1000);
  const hours = Math.floor(totalSec / 3600);
  const mins = Math.floor((totalSec % 3600) / 60);
  const secs = totalSec % 60;
  if (hours > 0) {
    return `+${hours}:${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
  }
  return `+${mins}:${String(secs).padStart(2, '0')}`;
}

export function RaceDetailPage() {
  const { slug = '' } = useParams();
  const { user } = useAuth();
  const canManageRaces = user?.role === 'admin' || user?.role === 'organizer';
  const [race, setRace] = useState<RaceDetail | null>(null);
  const [selectedDistanceId, setSelectedDistanceId] = useState<string>('');
  const [viewMode, setViewMode] = useState<'leaderboard' | 'live'>('leaderboard');
  const [genderFilter, setGenderFilter] = useState('');
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(1);
  const [leaderboard, setLeaderboard] = useState<LeaderboardEntry[]>([]);
  const [liveStandings, setLiveStandings] = useState<LiveStanding[]>([]);
  const [loading, setLoading] = useState(true);
  const [boardLoading, setBoardLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [boardError, setBoardError] = useState<string | null>(null);
  const [sharePayload, setSharePayload] = useState<StoryCardPayload | null>(null);

  const raceJsonLd = useMemo(() => {
    if (!race) return null;
    return {
      '@context': 'https://schema.org',
      '@type': 'SportsEvent',
      name: race.name,
      startDate: race.startDate,
      eventAttendanceMode: 'https://schema.org/OfflineEventAttendanceMode',
      location: {
        '@type': 'Place',
        name: race.city,
        address: {
          '@type': 'PostalAddress',
          addressLocality: race.city,
          addressCountry: 'BG',
        },
      },
      organizer: race.organizerName
        ? { '@type': 'Organization', name: race.organizerName }
        : undefined,
    };
  }, [race]);

  usePageMeta({
    title: race ? `${race.name} — Results & Leaderboard | RunHub` : 'Race Results | RunHub Bulgaria',
    description: race
      ? `Official results, distances (${race.distances.map((d) => d.label).join(', ')}), and leaderboard for ${race.name} in ${race.city}, Bulgaria.`
      : 'Official Bulgarian running race results and live standings on RunHub.',
    canonicalPath: `/races/${slug}`,
    jsonLd: raceJsonLd,
  });

  useEffect(() => {
    let active = true;
    const loadRace = async () => {
      const cached = readCache<RaceDetail>(`race:${slug}`, 1000 * 60 * 30);
      if (cached) {
        setRace(cached);
        setLoading(false);
        if (cached.distances.length > 0) {
          const preferred =
            cached.distances.find((d) => d.label === '21.1 km') ?? cached.distances[0];
          setSelectedDistanceId(preferred.id);
        }
        setViewMode(cached.status === 'live' ? 'live' : 'leaderboard');
      } else {
        setLoading(true);
      }
      setBoardLoading(true);
      setLeaderboard([]);
      setLiveStandings([]);
      setError(null);
      setBoardError(null);
      try {
        const detail = await api.getRaceDetail(slug);
        if (!active) return;
        writeCache(`race:${slug}`, detail);
        setRace(detail);
        if (detail.distances.length > 0) {
          const preferred =
            detail.distances.find((d) => d.label === '21.1 km') ?? detail.distances[0];
          setSelectedDistanceId(preferred.id);
        } else {
          setSelectedDistanceId('');
        }
        setViewMode(detail.status === 'live' ? 'live' : 'leaderboard');
        setPage(1);
      } catch (err) {
        if (active && !cached) setError(err instanceof Error ? err.message : 'Failed to load race');
      } finally {
        if (active) setLoading(false);
      }
    };
    void loadRace();
    return () => {
      active = false;
    };
  }, [slug]);

  useEffect(() => {
    setPage(1);
  }, [selectedDistanceId, genderFilter, search, viewMode]);

  useEffect(() => {
    if (!race) return;
    let active = true;

    const loadBoard = async (silent = false) => {
      if (!silent) {
        setBoardLoading(true);
        setBoardError(null);
      }
      try {
        if (viewMode === 'live') {
          const data = await api.getLiveStandings(race.slug, selectedDistanceId || undefined);
          if (active) setLiveStandings(data);
        } else {
          const data = await api.getLeaderboard(race.slug, {
            distanceId: selectedDistanceId || undefined,
            gender: genderFilter || undefined,
            q: search.trim() || undefined,
          });
          if (active) setLeaderboard(data);
        }
      } catch (err) {
        if (active && !silent) {
          setBoardError(err instanceof Error ? err.message : 'Failed to load standings');
        }
      } finally {
        if (active && !silent) {
          setBoardLoading(false);
        }
      }
    };

    void loadBoard(false);

    if (viewMode === 'live') {
      const interval = setInterval(() => void loadBoard(true), 5000);
      return () => {
        active = false;
        clearInterval(interval);
      };
    }

    return () => {
      active = false;
    };
  }, [race, selectedDistanceId, viewMode, genderFilter, search]);

  if (loading) {
    return (
      <div className="space-y-4">
        <LoadingNotice
          title="Loading race details..."
          subtitle="Fetching distances, editions, and official standings."
        />
        <div className="animate-pulse space-y-4 rounded-2xl border border-neutral-200 bg-white p-6">
          <div className="h-4 w-28 rounded bg-neutral-100" />
          <div className="h-7 w-72 rounded bg-neutral-200" />
          <div className="flex gap-4">
            <div className="h-3.5 w-24 rounded bg-neutral-100" />
            <div className="h-3.5 w-32 rounded bg-neutral-100" />
          </div>
        </div>
      </div>
    );
  }

  if (error || !race) {
    return (
      <div className="space-y-4">
        <Link to="/" className="inline-flex items-center gap-1.5 text-sm font-semibold text-[#FC4C02]">
          <ArrowLeft className="h-4 w-4" /> Back to races
        </Link>
        <div className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">
          {error ?? 'Race not found'}
        </div>
      </div>
    );
  }

  const activeDistance = race.distances.find((d) => d.id === selectedDistanceId);
  const isDistanceRanked = activeDistance?.rankingMode === 'distance';
  const distanceCheckpoints = race.checkpoints.filter(
    (cp) => cp.raceDistanceId === selectedDistanceId
  );
  const totalDistanceKm = activeDistance?.distanceKm ?? 1;

  const editions = race.editions ?? [];
  const multipleSameYearEditions =
    editions.length > 1 &&
    new Set(editions.map((e) => e.editionYear)).size < editions.length;

  const matchingCourseRecords = isDistanceRanked
    ? []
    : (race.courseRecords ?? []).filter(
        (cr) => !activeDistance || Math.abs(cr.distanceKm - activeDistance.distanceKm) <= 0.6
      );

  const finishedEntries = isDistanceRanked
    ? leaderboard.filter((e) => e.distanceAchievedKm != null && e.distanceAchievedKm > 0)
    : leaderboard.filter((e) => e.finishTimeMs !== null);
  const leaderTimeMs = !isDistanceRanked ? (finishedEntries[0]?.finishTimeMs ?? null) : null;
  const leaderDistanceKm = isDistanceRanked ? (finishedEntries[0]?.distanceAchievedKm ?? null) : null;
  const getDisplayRank = (entry: LeaderboardEntry): number | null =>
    genderFilter ? (entry.genderRank ?? entry.overallRank) : entry.overallRank;
  const showPodium =
    !boardLoading && viewMode === 'leaderboard' && !search.trim() && page === 1 && finishedEntries.length >= 2;
  const podiumEntries = finishedEntries.slice(0, 3);

  const totalPages = Math.max(1, Math.ceil(leaderboard.length / PAGE_SIZE));
  const safePage = Math.min(page, totalPages);
  const pagedLeaderboard = leaderboard.slice((safePage - 1) * PAGE_SIZE, safePage * PAGE_SIZE);

  return (
    <div className="space-y-5">
      <Link
        to="/races"
        className="inline-flex items-center gap-1.5 text-xs font-semibold text-neutral-500 hover:text-neutral-900"
      >
        <ArrowLeft className="h-3.5 w-3.5" /> All Bulgarian races
      </Link>

      {/* Race Summary Header */}
      <div className="overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
        <div className="p-4 sm:p-6">
          <div className="flex flex-wrap items-center justify-between gap-2.5">
            <div className="flex flex-wrap items-center gap-2">
              <StatusBadge status={race.status} />
              <SurfaceBadge surface={race.surface} label={race.surfaceBadge} />
              {race.organizerName && (
                <span className="text-xs font-medium text-neutral-500">· {race.organizerName}</span>
              )}
            </div>

            <div className="flex flex-wrap gap-2">
              {race.registrationUrl && (
                <a
                  href={race.registrationUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex items-center gap-1.5 rounded-xl border border-neutral-200 bg-white px-3 py-1.5 text-xs font-semibold text-neutral-700 hover:bg-neutral-50"
                >
                  Official site <ExternalLink className="h-3.5 w-3.5" />
                </a>
              )}
              {canManageRaces && (
                <Link
                  to={`/timing?race=${race.slug}`}
                  className="inline-flex items-center gap-1.5 rounded-xl border border-neutral-200 bg-neutral-50 px-3 py-1.5 text-xs font-semibold text-neutral-700 hover:border-neutral-300"
                >
                  <Radio className="h-3.5 w-3.5 text-[#FC4C02]" /> Organizer timing
                </Link>
              )}
            </div>
          </div>

          <h1 className="mt-3 text-xl font-extrabold tracking-tight text-neutral-900 sm:text-3xl">
            {race.name}
          </h1>

          <div className="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1.5 text-xs text-neutral-500 sm:gap-x-5 sm:text-sm">
            <span className="inline-flex items-center gap-1.5">
              <MapPin className="h-4 w-4 text-neutral-400" />
              {race.city}
              {race.region && race.region !== race.city ? `, ${race.region}` : ''}
            </span>
            <span className="inline-flex items-center gap-1.5">
              <Calendar className="h-4 w-4 text-neutral-400" />
              {new Date(race.startDate).toLocaleString('en-GB', {
                day: '2-digit',
                month: 'short',
                year: 'numeric',
                hour: '2-digit',
                minute: '2-digit',
              })}
            </span>
            {activeDistance && activeDistance.elevationGainM > 0 && (
              <span className="inline-flex items-center gap-1 font-medium text-[#B45309]">
                <Mountain className="h-4 w-4" /> +{activeDistance.elevationGainM}m gain
              </span>
            )}
          </div>

          {/* Multi-Year / Editions Switcher */}
          {editions.length > 1 && (
            <div className="mt-4 border-t border-neutral-100 pt-3">
              <div className="mb-2 flex items-center justify-between">
                <span className="text-[11px] font-bold uppercase tracking-wider text-neutral-400">
                  Editions ({editions.length})
                </span>
                {race.seriesName && (
                  <span className="truncate text-[11px] font-semibold text-neutral-500">
                    {race.seriesName}
                  </span>
                )}
              </div>
              <div className="no-scrollbar flex flex-nowrap items-center gap-1.5 overflow-x-auto pb-0.5">
                {editions.map((ed) => {
                  const isCurrent = ed.slug === race.slug;
                  const label = multipleSameYearEditions
                    ? new Date(ed.startDate).toLocaleDateString('en-GB', {
                        day: '2-digit',
                        month: 'short',
                        year: 'numeric',
                      })
                    : String(ed.editionYear);
                  return (
                    <Link
                      key={ed.id}
                      to={`/races/${ed.slug}`}
                      className={`inline-flex shrink-0 items-center gap-1.5 rounded-lg px-2.5 py-1.5 text-xs font-bold transition ${
                        isCurrent
                          ? 'bg-neutral-900 text-white'
                          : 'border border-neutral-200 bg-neutral-50 text-neutral-700 hover:border-neutral-300 hover:bg-white'
                      }`}
                    >
                      <span className="font-mono-time">{label}</span>
                      {ed.finishersCount > 0 && (
                        <span
                          className={`rounded-full px-1.5 py-0.5 font-mono-time text-[10px] ${
                            isCurrent
                              ? 'bg-white/15 text-white'
                              : 'bg-neutral-200/70 text-neutral-600'
                          }`}
                        >
                          {ed.finishersCount}
                        </span>
                      )}
                    </Link>
                  );
                })}
              </div>
            </div>
          )}
        </div>

        {/* Underline Distance Tabs */}
        {race.distances.length > 0 && (
          <div className="no-scrollbar flex flex-nowrap gap-5 overflow-x-auto border-t border-neutral-200 bg-neutral-50/70 px-4 sm:gap-6 sm:px-6">
            {race.distances.map((dist) => {
              const active = selectedDistanceId === dist.id;
              return (
                <button
                  key={dist.id}
                  type="button"
                  onClick={() => setSelectedDistanceId(dist.id)}
                  className={`shrink-0 border-b-2 py-3 text-xs font-extrabold uppercase tracking-wide transition ${
                    active
                      ? 'border-[#FC4C02] text-neutral-900'
                      : 'border-transparent text-neutral-500 hover:text-neutral-800'
                  }`}
                >
                  {dist.label}
                </button>
              );
            })}
          </div>
        )}
      </div>

      {/* Mode Switch + Search / Gender Filter */}
      <div className="flex flex-col gap-2.5 sm:flex-row sm:items-center sm:justify-between">
        <div className="grid grid-cols-2 rounded-xl border border-neutral-200 bg-white p-1 shadow-[0_1px_2px_rgba(0,0,0,0.03)] sm:inline-flex">
          <button
            type="button"
            onClick={() => setViewMode('live')}
            className={`inline-flex items-center justify-center gap-1.5 rounded-lg px-3 py-2 text-xs font-bold transition sm:px-3.5 sm:py-1.5 ${
              viewMode === 'live'
                ? 'bg-neutral-900 text-white'
                : 'text-neutral-500 hover:text-neutral-900'
            }`}
          >
            <Radio className="h-3.5 w-3.5 text-[#FC4C02]" />
            Live Checkpoints
          </button>
          <button
            type="button"
            onClick={() => setViewMode('leaderboard')}
            className={`inline-flex items-center justify-center gap-1.5 rounded-lg px-3 py-2 text-xs font-bold transition sm:px-3.5 sm:py-1.5 ${
              viewMode === 'leaderboard'
                ? 'bg-neutral-900 text-white'
                : 'text-neutral-500 hover:text-neutral-900'
            }`}
          >
            <Trophy className="h-3.5 w-3.5" />
            Official Results
          </button>
        </div>

        {viewMode === 'leaderboard' && (
          <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
            <div className="relative w-full sm:w-56">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-neutral-400" />
              <input
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Find runner, bib, club..."
                className="w-full rounded-xl border border-neutral-200 bg-white py-2 pl-8 pr-3 text-xs text-neutral-900 placeholder-neutral-400 outline-none focus:border-[#FC4C02] sm:py-1.5"
              />
            </div>
            <div className="grid grid-cols-3 gap-1.5 sm:flex">
              {['', 'M', 'F'].map((g) => (
                <button
                  key={g}
                  type="button"
                  onClick={() => setGenderFilter(g)}
                  className={`rounded-xl px-3 py-2 text-xs font-bold transition sm:rounded-lg sm:py-1.5 ${
                    genderFilter === g
                      ? 'bg-neutral-900 text-white'
                      : 'border border-neutral-200 bg-white text-neutral-600 hover:text-neutral-900'
                  }`}
                >
                  {g === '' ? 'All' : g === 'M' ? 'Men' : 'Women'}
                </button>
              ))}
            </div>
          </div>
        )}
      </div>

      {/* LIVE VIEW */}
      {viewMode === 'live' ? (
        <div className="space-y-4">
          {distanceCheckpoints.length > 0 && (
            <div className="rounded-2xl border border-neutral-200 bg-white p-4 shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
              <div className="mb-3 flex items-center justify-between text-xs">
                <span className="flex items-center gap-1.5 font-bold uppercase tracking-wider text-neutral-500">
                  <Flag className="h-3.5 w-3.5 text-[#FC4C02]" />
                  Course Checkpoints ({activeDistance?.label})
                </span>
                <span className="inline-flex items-center gap-1.5 font-semibold text-[#DC2626]">
                  <span className="h-2 w-2 animate-pulse rounded-full bg-[#DC2626]" />
                  Auto-updating live
                </span>
              </div>
              <div className="grid grid-cols-2 gap-2 sm:grid-cols-3 lg:grid-cols-5">
                {distanceCheckpoints.map((cp) => {
                  const runnersAtCp = liveStandings.filter(
                    (s) => s.lastCheckpointName === cp.name
                  ).length;
                  return (
                    <div
                      key={cp.id}
                      className={`rounded-xl border p-2.5 ${
                        runnersAtCp > 0
                          ? 'border-orange-200 bg-orange-50/70'
                          : 'border-neutral-200 bg-neutral-50'
                      }`}
                    >
                      <div className="flex items-center justify-between text-[11px] font-bold text-neutral-500">
                        <span>CP {cp.orderIndex}</span>
                        <span className="font-mono-time text-neutral-700">{cp.distanceKm} km</span>
                      </div>
                      <div className="mt-1 truncate text-xs font-bold text-neutral-900">
                        {cp.name}
                      </div>
                      <div className="mt-1 text-[11px] text-neutral-500">
                        {runnersAtCp > 0 ? (
                          <span className="font-semibold text-[#FC4C02]">
                            {runnersAtCp} runner{runnersAtCp > 1 ? 's' : ''}
                          </span>
                        ) : (
                          'Waiting'
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
          )}

          {/* Mobile Live Standings Cards */}
          <div className="divide-y divide-neutral-100 overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)] sm:hidden">
            {boardLoading && liveStandings.length === 0 ? (
              <div className="flex flex-col items-center justify-center gap-2 px-4 py-10 text-center">
                <Loader2 className="h-5 w-5 animate-spin text-[#FC4C02]" />
                <p className="text-sm font-semibold text-neutral-800">Loading live standings...</p>
                <p className="text-xs text-neutral-500">Fetching latest checkpoint splits.</p>
              </div>
            ) : boardError ? (
              <div className="px-4 py-8 text-center text-sm text-red-600">{boardError}</div>
            ) : liveStandings.length === 0 ? (
              <div className="px-4 py-10 text-center text-sm text-neutral-500">
                No live splits recorded yet for this distance.
              </div>
            ) : (
              liveStandings.map((row) => {
                const pct = Math.min(
                  100,
                  Math.round((row.lastCheckpointKm / totalDistanceKm) * 100)
                );
                return (
                  <div key={`${row.bibNumber}-${row.liveRank}-m`} className="space-y-2 p-3.5">
                    <div className="flex items-start justify-between gap-2">
                      <div className="flex min-w-0 items-center gap-2">
                        <span className="font-mono-time text-sm font-extrabold text-[#FC4C02]">
                          {row.liveRank}
                        </span>
                        <div className="min-w-0">
                          <div className="truncate text-sm font-bold text-neutral-900">
                            {row.runnerName}
                          </div>
                          <div className="text-[11px] text-neutral-500">
                            #{row.bibNumber} · {row.gender}
                            {row.club ? ` · ${row.club}` : ''}
                          </div>
                        </div>
                      </div>
                      <div className="shrink-0 text-right">
                        <div className="font-mono-time text-sm font-extrabold text-neutral-900">
                          {row.elapsedFormatted}
                        </div>
                        <div className="font-mono-time text-[11px] text-neutral-500">
                          {row.currentPacePerKm ? `${row.currentPacePerKm} /km` : '—'}
                        </div>
                      </div>
                    </div>
                    <div>
                      <div className="flex items-center justify-between text-[11px] text-neutral-500">
                        <span className="font-semibold text-neutral-800">
                          {row.lastCheckpointName}
                        </span>
                        <span className="font-mono-time">
                          {row.lastCheckpointKm} km ({pct}%)
                        </span>
                      </div>
                      <div className="mt-1 h-1.5 w-full overflow-hidden rounded-full bg-neutral-100">
                        <div
                          className="h-full rounded-full bg-[#FC4C02]"
                          style={{ width: `${pct}%` }}
                        />
                      </div>
                    </div>
                  </div>
                );
              })
            )}
          </div>

          <div className="hidden overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)] sm:block">
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-neutral-200 bg-neutral-50 text-[11px] font-bold uppercase tracking-wider text-neutral-500">
                  <tr>
                    <th className="px-4 py-3">#</th>
                    <th className="px-4 py-3">Runner</th>
                    <th className="px-4 py-3">Checkpoint progress</th>
                    <th className="px-4 py-3 text-right">Elapsed</th>
                    <th className="px-4 py-3 text-right">Pace</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-neutral-100">
                  {boardLoading && liveStandings.length === 0 ? (
                    <tr>
                      <td colSpan={5} className="px-4 py-12 text-center">
                        <div className="inline-flex flex-col items-center gap-2">
                          <Loader2 className="h-5 w-5 animate-spin text-[#FC4C02]" />
                          <span className="text-sm font-semibold text-neutral-800">
                            Loading live standings...
                          </span>
                          <span className="text-xs text-neutral-500">
                            Fetching latest checkpoint splits.
                          </span>
                        </div>
                      </td>
                    </tr>
                  ) : boardError ? (
                    <tr>
                      <td colSpan={5} className="px-4 py-8 text-center text-sm text-red-600">
                        {boardError}
                      </td>
                    </tr>
                  ) : liveStandings.length === 0 ? (
                    <tr>
                      <td colSpan={5} className="px-4 py-10 text-center text-sm text-neutral-500">
                        No live splits recorded yet for this distance.
                      </td>
                    </tr>
                  ) : (
                    liveStandings.map((row) => {
                      const pct = Math.min(
                        100,
                        Math.round((row.lastCheckpointKm / totalDistanceKm) * 100)
                      );
                      return (
                        <tr key={`${row.bibNumber}-${row.liveRank}`} className="hover:bg-neutral-50">
                          <td className="px-4 py-3 font-mono-time font-extrabold text-[#FC4C02]">
                            {row.liveRank}
                          </td>
                          <td className="px-4 py-3">
                            <div className="flex items-center gap-2">
                              <span className="rounded bg-neutral-100 px-1.5 py-0.5 font-mono-time text-xs text-neutral-600">
                                #{row.bibNumber}
                              </span>
                              <span className="font-bold text-neutral-900">{row.runnerName}</span>
                            </div>
                            <div className="mt-0.5 text-xs text-neutral-500">
                              {row.gender} {row.club ? `· ${row.club}` : ''}
                            </div>
                          </td>
                          <td className="min-w-[200px] px-4 py-3">
                            <div className="flex items-center justify-between text-xs">
                              <span className="font-semibold text-neutral-800">
                                {row.lastCheckpointName}
                              </span>
                              <span className="font-mono-time text-neutral-500">
                                {row.lastCheckpointKm} km ({pct}%)
                              </span>
                            </div>
                            <div className="mt-1.5 h-1.5 w-full overflow-hidden rounded-full bg-neutral-100">
                              <div
                                className="h-full rounded-full bg-[#FC4C02]"
                                style={{ width: `${pct}%` }}
                              />
                            </div>
                          </td>
                          <td className="px-4 py-3 text-right font-mono-time font-bold text-neutral-900">
                            {row.elapsedFormatted}
                          </td>
                          <td className="px-4 py-3 text-right font-mono-time text-neutral-600">
                            {row.currentPacePerKm ? `${row.currentPacePerKm} /km` : '—'}
                          </td>
                        </tr>
                      );
                    })
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      ) : (
        /* OFFICIAL RESULTS VIEW */
        <div className="space-y-4">
          {/* Course Records Bar (Men & Women across all editions of this series) */}
          {editions.length > 1 && matchingCourseRecords.length > 0 && (
            <div className="grid gap-2.5 sm:grid-cols-2">
              {matchingCourseRecords.map((cr) => (
                <Link
                  key={`${cr.distanceLabel}-${cr.gender}`}
                  to={`/runners/${cr.runnerSlug}`}
                  className="flex items-center justify-between gap-3 rounded-xl border border-neutral-200 bg-white px-4 py-3 shadow-[0_1px_2px_rgba(0,0,0,0.03)] transition hover:border-neutral-300"
                >
                  <div className="min-w-0">
                    <div className="flex items-center gap-1.5 text-[11px] font-bold uppercase tracking-wider text-neutral-500">
                      <Trophy className="h-3.5 w-3.5 text-[#FC4C02]" />
                      {cr.gender === 'M' ? "Men's" : "Women's"} Course Record · {cr.editionYear}
                    </div>
                    <div className="mt-0.5 truncate text-sm font-extrabold text-neutral-900">
                      {cr.runnerName}
                    </div>
                  </div>
                  <div className="shrink-0 text-right">
                    <div className="font-mono-time text-base font-extrabold text-neutral-900">
                      {cr.finishTimeFormatted}
                    </div>
                    {cr.pacePerKm && (
                      <div className="font-mono-time text-[11px] font-semibold text-neutral-500">
                        {cr.pacePerKm} /km
                      </div>
                    )}
                  </div>
                </Link>
              ))}
            </div>
          )}

          {showPodium && (
            <div className="grid gap-3 sm:grid-cols-3">
              {podiumEntries.map((entry, idx) => {
                const borderAccent =
                  idx === 0
                    ? 'border-l-4 border-l-amber-400'
                    : idx === 1
                      ? 'border-l-4 border-l-neutral-400'
                      : 'border-l-4 border-l-amber-700';
                const labelColor =
                  idx === 0
                    ? 'text-[#B45309]'
                    : idx === 1
                      ? 'text-neutral-600'
                      : 'text-amber-800';
                return (
                  <Link
                    key={entry.resultId}
                    to={`/runners/${entry.runnerSlug}`}
                    className={`rounded-2xl border border-neutral-200 bg-white p-4 shadow-[0_1px_2px_rgba(0,0,0,0.04)] transition hover:border-neutral-300 ${borderAccent}`}
                  >
                    <div className="flex items-center justify-between">
                      <span className={`inline-flex items-center gap-1 text-xs font-extrabold ${labelColor}`}>
                        <Medal className="h-3.5 w-3.5" /> #{getDisplayRank(entry)} Place
                      </span>
                      <span className="font-mono-time text-xs text-neutral-400">
                        {entry.bibNumber ? `#${entry.bibNumber}` : ''}
                      </span>
                    </div>
                    <div className="mt-2 truncate text-base font-extrabold text-neutral-900">
                      {entry.runnerName}
                    </div>
                    <div className="text-xs text-neutral-500">
                      {entry.club ?? entry.category ?? entry.gender}
                    </div>
                    <div className="mt-3 flex items-baseline justify-between border-t border-neutral-100 pt-2.5">
                      {isDistanceRanked && entry.distanceAchievedKm != null ? (
                        <>
                          <div>
                            <span className="font-mono-time text-lg font-extrabold text-neutral-900">
                              {Number(entry.distanceAchievedKm).toFixed(2)} km
                            </span>
                            {entry.lapsCompleted != null && (
                              <span className="ml-1.5 font-mono-time text-xs font-semibold text-neutral-500">
                                ({entry.lapsCompleted} laps)
                              </span>
                            )}
                          </div>
                          <span className="font-mono-time text-xs font-semibold text-neutral-500">
                            {entry.finishTimeFormatted ?? '—'}
                            {entry.pacePerKm ? ` · ${entry.pacePerKm}/km` : ''}
                          </span>
                        </>
                      ) : (
                        <>
                          <span className="font-mono-time text-lg font-extrabold text-neutral-900">
                            {entry.finishTimeFormatted}
                          </span>
                          <span className="font-mono-time text-xs font-semibold text-neutral-500">
                            {entry.pacePerKm} /km
                          </span>
                        </>
                      )}
                    </div>
                  </Link>
                );
              })}
            </div>
          )}

          <div className="overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
            {/* Mobile Official Results Cards (Zero Horizontal Scroll) */}
            <div className="divide-y divide-neutral-100 sm:hidden">
              {boardLoading ? (
                <div className="space-y-3 p-4">
                  <div className="flex items-center justify-center gap-2 py-2 text-sm font-semibold text-neutral-800">
                    <Loader2 className="h-4 w-4 animate-spin text-[#FC4C02]" />
                    Loading official results...
                  </div>
                  {[0, 1, 2, 3].map((i) => (
                    <div
                      key={i}
                      className="flex animate-pulse items-center justify-between gap-3 rounded-xl border border-neutral-100 bg-neutral-50/70 px-3 py-3"
                    >
                      <div className="flex items-center gap-2.5">
                        <div className="h-7 w-7 rounded-lg bg-neutral-200" />
                        <div className="space-y-1.5">
                          <div className="h-3.5 w-32 rounded bg-neutral-200" />
                          <div className="h-2.5 w-20 rounded bg-neutral-100" />
                        </div>
                      </div>
                      <div className="h-4 w-14 rounded bg-neutral-200" />
                    </div>
                  ))}
                </div>
              ) : boardError ? (
                <div className="px-4 py-10 text-center text-sm text-red-600">{boardError}</div>
              ) : pagedLeaderboard.length === 0 ? (
                <div className="px-4 py-10 text-center text-sm text-neutral-500">
                  {search.trim() || genderFilter
                    ? 'No finishers match your current filter.'
                    : 'No official results recorded for this distance yet.'}
                </div>
              ) : (
                pagedLeaderboard.map((row) => {
                  const displayRank = getDisplayRank(row);
                  return (
                  <div
                    key={`${row.resultId}-m`}
                    className="flex items-center justify-between gap-2.5 px-3.5 py-3"
                  >
                    <div className="flex min-w-0 items-center gap-2.5">
                      <span
                        className={`flex h-7 w-7 shrink-0 items-center justify-center rounded-lg font-mono-time text-xs font-extrabold ${
                          displayRank === 1
                            ? 'bg-amber-100 text-[#B45309]'
                            : displayRank !== null && displayRank <= 3
                              ? 'bg-neutral-200 text-neutral-900'
                              : 'bg-neutral-100 text-neutral-500'
                        }`}
                      >
                        {displayRank ?? row.status.toUpperCase()}
                      </span>
                      <div className="min-w-0">
                        <Link
                          to={`/runners/${row.runnerSlug}`}
                          className="block truncate text-sm font-bold text-neutral-900 active:text-[#FC4C02]"
                        >
                          {row.runnerName}
                        </Link>
                        <div className="truncate text-[11px] text-neutral-500">
                          {row.bibNumber ? `#${row.bibNumber} · ` : ''}
                          {row.category ?? row.gender}
                          {row.club ? ` · ${row.club}` : ''}
                        </div>
                      </div>
                    </div>

                    <div className="flex shrink-0 items-center gap-1.5">
                      <div className="text-right">
                        {isDistanceRanked && row.distanceAchievedKm != null ? (
                          <>
                            <div className="font-mono-time text-sm font-extrabold text-neutral-900">
                              {Number(row.distanceAchievedKm).toFixed(2)} km
                            </div>
                            <div className="font-mono-time text-[11px] text-neutral-500">
                              {row.lapsCompleted != null ? `${row.lapsCompleted} laps · ` : ''}
                              {row.finishTimeFormatted ?? '—'}
                              {row.pacePerKm ? ` · ${row.pacePerKm}/km` : ''}
                            </div>
                          </>
                        ) : (
                          <>
                            <div className="font-mono-time text-sm font-extrabold text-neutral-900">
                              {row.finishTimeFormatted ?? '—'}
                            </div>
                            <div className="font-mono-time text-[11px] text-neutral-500">
                              {row.pacePerKm ? `${row.pacePerKm} /km` : '—'}
                              {row.finishTimeMs !== null &&
                              leaderTimeMs !== null &&
                              row.finishTimeMs > leaderTimeMs
                                ? ` · ${formatGapMs(row.finishTimeMs - leaderTimeMs)}`
                                : ''}
                            </div>
                          </>
                        )}
                      </div>
                      {(row.finishTimeFormatted || row.distanceAchievedKm != null) && (
                        <button
                          type="button"
                          aria-label="Share story card"
                          onClick={() =>
                            setSharePayload({
                              kind: 'race_finish',
                              raceName: race.name,
                              city: race.city,
                              dateIso: race.startDate,
                              distanceLabel: row.distanceLabel,
                              runnerName: row.runnerName,
                              club: row.club,
                              finishTimeFormatted:
                                isDistanceRanked && row.distanceAchievedKm != null
                                  ? `${Number(row.distanceAchievedKm).toFixed(2)} km`
                                  : row.finishTimeFormatted!,
                              pacePerKm: row.pacePerKm,
                              overallRank: row.overallRank,
                              genderRank: row.genderRank,
                              gender: row.gender,
                              category: row.category,
                              shareUrl: `${window.location.origin}/races/${race.slug}`,
                            })
                          }
                          className="flex h-9 w-9 items-center justify-center rounded-xl text-neutral-400 active:bg-neutral-100 active:text-[#FC4C02]"
                        >
                          <Share2 className="h-4 w-4" />
                        </button>
                      )}
                    </div>
                  </div>
                  );
                })
              )}
            </div>

            <div className="hidden overflow-x-auto sm:block">
              <table className="w-full text-left text-sm">
                <thead className="sticky top-0 border-b border-neutral-200 bg-neutral-50 text-[11px] font-bold uppercase tracking-wider text-neutral-500">
                  <tr>
                    <th className="px-4 py-3">Rank</th>
                    <th className="px-4 py-3">Bib</th>
                    <th className="px-4 py-3">Runner</th>
                    <th className="px-4 py-3">Category</th>
                    {isDistanceRanked ? (
                      <>
                        <th className="px-4 py-3 text-right">Distance</th>
                        <th className="px-4 py-3 text-right">Time</th>
                      </>
                    ) : (
                      <>
                        <th className="px-4 py-3 text-right">Time</th>
                        <th className="px-4 py-3 text-right">Gap</th>
                      </>
                    )}
                    <th className="px-4 py-3 text-right">Pace</th>
                    <th className="w-10 px-3 py-3" />
                  </tr>
                </thead>
                <tbody className="divide-y divide-neutral-100">
                  {boardLoading ? (
                    <>
                      <tr>
                        <td colSpan={8} className="px-4 py-6 text-center">
                          <div className="inline-flex items-center gap-2.5 rounded-full border border-orange-200 bg-orange-50/70 px-4 py-1.5 text-xs font-semibold text-neutral-800">
                            <Loader2 className="h-3.5 w-3.5 animate-spin text-[#FC4C02]" />
                            Loading official results{activeDistance ? ` for ${activeDistance.label}` : ''}...
                          </div>
                        </td>
                      </tr>
                      {[0, 1, 2, 3, 4].map((i) => (
                        <tr key={`skeleton-${i}`} className="animate-pulse">
                          <td className="px-4 py-3.5">
                            <div className="h-3.5 w-6 rounded bg-neutral-200" />
                          </td>
                          <td className="px-4 py-3.5">
                            <div className="h-3.5 w-10 rounded bg-neutral-100" />
                          </td>
                          <td className="px-4 py-3.5">
                            <div className="h-3.5 w-40 rounded bg-neutral-200" />
                          </td>
                          <td className="px-4 py-3.5">
                            <div className="h-3.5 w-16 rounded bg-neutral-100" />
                          </td>
                          <td className="px-4 py-3.5 text-right">
                            <div className="ml-auto h-3.5 w-16 rounded bg-neutral-200" />
                          </td>
                          <td className="px-4 py-3.5 text-right">
                            <div className="ml-auto h-3.5 w-12 rounded bg-neutral-100" />
                          </td>
                          <td className="px-4 py-3.5 text-right">
                            <div className="ml-auto h-3.5 w-14 rounded bg-neutral-100" />
                          </td>
                          <td className="px-3 py-3.5" />
                        </tr>
                      ))}
                    </>
                  ) : boardError ? (
                    <tr>
                      <td colSpan={8} className="px-4 py-10 text-center text-sm text-red-600">
                        {boardError}
                      </td>
                    </tr>
                  ) : pagedLeaderboard.length === 0 ? (
                    <tr>
                      <td colSpan={8} className="px-4 py-10 text-center text-sm text-neutral-500">
                        {search.trim() || genderFilter
                          ? 'No finishers match your current filter.'
                          : 'No official results recorded for this distance yet.'}
                      </td>
                    </tr>
                  ) : (
                    pagedLeaderboard.map((row) => {
                      const displayRank = getDisplayRank(row);
                      return (
                      <tr key={row.resultId} className="hover:bg-neutral-50">
                        <td className="px-4 py-3 font-mono-time text-xs font-extrabold">
                          {displayRank ? (
                            <span
                              className={
                                displayRank === 1
                                  ? 'text-[#B45309]'
                                  : displayRank <= 3
                                    ? 'text-neutral-900'
                                    : 'text-neutral-500'
                              }
                            >
                              {displayRank}
                            </span>
                          ) : (
                            <span className="uppercase text-neutral-400">{row.status}</span>
                          )}
                        </td>
                        <td className="px-4 py-3 font-mono-time text-xs text-neutral-400">
                          {row.bibNumber ? `#${row.bibNumber}` : '—'}
                        </td>
                        <td className="px-4 py-3">
                          <Link
                            to={`/runners/${row.runnerSlug}`}
                            className="font-semibold text-neutral-900 hover:text-[#FC4C02]"
                          >
                            {row.runnerName}
                          </Link>
                          {row.club && <div className="text-xs text-neutral-500">{row.club}</div>}
                        </td>
                        <td className="px-4 py-3 text-xs text-neutral-600">
                          <span>{row.category ?? row.gender}</span>
                          {genderFilter && row.overallRank && row.overallRank !== displayRank ? (
                            <span className="ml-1.5 text-neutral-400">
                              (Overall #{row.overallRank})
                            </span>
                          ) : !genderFilter && row.genderRank ? (
                            <span className="ml-1.5 text-neutral-400">
                              ({row.gender} #{row.genderRank})
                            </span>
                          ) : null}
                        </td>
                        {isDistanceRanked ? (
                          <>
                            <td className="px-4 py-3 text-right">
                              <div className="font-mono-time font-bold text-neutral-900">
                                {row.distanceAchievedKm != null
                                  ? `${Number(row.distanceAchievedKm).toFixed(2)} km`
                                  : '—'}
                              </div>
                              <div className="font-mono-time text-[11px] text-neutral-400">
                                {row.lapsCompleted != null ? `${row.lapsCompleted} laps` : ''}
                                {row.distanceAchievedKm != null &&
                                leaderDistanceKm != null &&
                                Number(row.distanceAchievedKm) < Number(leaderDistanceKm)
                                  ? `${row.lapsCompleted != null ? ' · ' : ''}-${(
                                      Number(leaderDistanceKm) - Number(row.distanceAchievedKm)
                                    ).toFixed(2)} km`
                                  : ''}
                              </div>
                            </td>
                            <td className="px-4 py-3 text-right font-mono-time text-xs font-semibold text-neutral-600">
                              {row.finishTimeFormatted ?? '—'}
                            </td>
                          </>
                        ) : (
                          <>
                            <td className="px-4 py-3 text-right font-mono-time font-bold text-neutral-900">
                              {row.finishTimeFormatted ?? '—'}
                            </td>
                            <td className="px-4 py-3 text-right font-mono-time text-xs text-neutral-400">
                              {row.finishTimeMs !== null && leaderTimeMs !== null
                                ? formatGapMs(row.finishTimeMs - leaderTimeMs)
                                : '—'}
                            </td>
                          </>
                        )}
                        <td className="px-4 py-3 text-right font-mono-time text-xs font-semibold text-neutral-600">
                          {row.pacePerKm ? `${row.pacePerKm} /km` : '—'}
                        </td>
                        <td className="px-3 py-3 text-right">
                          {(row.finishTimeFormatted || row.distanceAchievedKm != null) && (
                            <button
                              type="button"
                              title="Share story card"
                              onClick={() =>
                                setSharePayload({
                                  kind: 'race_finish',
                                  raceName: race.name,
                                  city: race.city,
                                  dateIso: race.startDate,
                                  distanceLabel: row.distanceLabel,
                                  runnerName: row.runnerName,
                                  club: row.club,
                                  finishTimeFormatted:
                                    isDistanceRanked && row.distanceAchievedKm != null
                                      ? `${Number(row.distanceAchievedKm).toFixed(2)} km`
                                      : row.finishTimeFormatted!,
                                  pacePerKm: row.pacePerKm,
                                  overallRank: row.overallRank,
                                  genderRank: row.genderRank,
                                  gender: row.gender,
                                  category: row.category,
                                  shareUrl: `${window.location.origin}/races/${race.slug}`,
                                })
                              }
                              className="rounded-lg p-1.5 text-neutral-400 transition hover:bg-neutral-100 hover:text-[#FC4C02]"
                            >
                              <Share2 className="h-4 w-4" />
                            </button>
                          )}
                        </td>
                      </tr>
                      );
                    })
                  )}
                </tbody>
              </table>
            </div>

            {/* Clean Pagination Bar */}
            {!boardLoading && leaderboard.length > PAGE_SIZE && (
              <div className="flex items-center justify-between border-t border-neutral-200 bg-neutral-50 px-4 py-3 text-xs text-neutral-600">
                <span>
                  Showing {(safePage - 1) * PAGE_SIZE + 1}–
                  {Math.min(safePage * PAGE_SIZE, leaderboard.length)} of {leaderboard.length}{' '}
                  finishers
                </span>
                <div className="flex items-center gap-1.5">
                  <button
                    type="button"
                    disabled={safePage <= 1}
                    onClick={() => setPage((p) => Math.max(1, p - 1))}
                    className="inline-flex items-center gap-1 rounded-lg border border-neutral-200 bg-white px-2.5 py-1 font-semibold text-neutral-700 hover:bg-neutral-50 disabled:opacity-40"
                  >
                    <ChevronLeft className="h-3.5 w-3.5" /> Prev
                  </button>
                  <span className="px-2 font-mono-time font-semibold">
                    {safePage} / {totalPages}
                  </span>
                  <button
                    type="button"
                    disabled={safePage >= totalPages}
                    onClick={() => setPage((p) => Math.min(totalPages, p + 1))}
                    className="inline-flex items-center gap-1 rounded-lg border border-neutral-200 bg-white px-2.5 py-1 font-semibold text-neutral-700 hover:bg-neutral-50 disabled:opacity-40"
                  >
                    Next <ChevronRight className="h-3.5 w-3.5" />
                  </button>
                </div>
              </div>
            )}
          </div>
        </div>
      )}

      <StoryShareModal payload={sharePayload} onClose={() => setSharePayload(null)} />
    </div>
  );
}
