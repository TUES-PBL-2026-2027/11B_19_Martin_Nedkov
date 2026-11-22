import {
  ArrowLeft,
  Calendar,
  ExternalLink,
  Flag,
  Flame,
  MapPin,
  Medal,
  Mountain,
  Radio,
  Search,
  Trophy,
} from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../api/client';
import { StatusBadge, SurfaceBadge } from '../components/StatusBadge';
import type { LeaderboardEntry, LiveStanding, RaceDetail } from '../types/api';

function formatGapMs(gapMs: number): string {
  if (gapMs <= 0) return 'Leader';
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
  const [race, setRace] = useState<RaceDetail | null>(null);
  const [selectedDistanceId, setSelectedDistanceId] = useState<string>('');
  const [viewMode, setViewMode] = useState<'leaderboard' | 'live'>('leaderboard');
  const [genderFilter, setGenderFilter] = useState('');
  const [search, setSearch] = useState('');
  const [leaderboard, setLeaderboard] = useState<LeaderboardEntry[]>([]);
  const [liveStandings, setLiveStandings] = useState<LiveStanding[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    const loadRace = async () => {
      setLoading(true);
      setError(null);
      try {
        const detail = await api.getRaceDetail(slug);
        if (!active) return;
        setRace(detail);
        if (detail.distances.length > 0) {
          // Prefer a distance that matches active results (or first distance)
          const preferred =
            detail.distances.find((d) => d.label === '21.1 km') ?? detail.distances[0];
          setSelectedDistanceId(preferred.id);
        }
        setViewMode(detail.status === 'live' ? 'live' : 'leaderboard');
      } catch (err) {
        if (active) setError(err instanceof Error ? err.message : 'Failed to load race');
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
    if (!race) return;
    let active = true;

    const loadBoard = async () => {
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
        if (active) setError(err instanceof Error ? err.message : 'Failed to load standings');
      }
    };

    void loadBoard();

    if (viewMode === 'live') {
      const interval = setInterval(() => void loadBoard(), 5000);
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
    return <div className="h-64 animate-pulse rounded-2xl border border-slate-800 bg-[#111927]" />;
  }

  if (error || !race) {
    return (
      <div className="space-y-4">
        <Link to="/" className="inline-flex items-center gap-1.5 text-sm text-emerald-400 hover:underline">
          <ArrowLeft className="h-4 w-4" /> Back to races
        </Link>
        <div className="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-200">
          {error ?? 'Race not found'}
        </div>
      </div>
    );
  }

  const activeDistance = race.distances.find((d) => d.id === selectedDistanceId);
  const distanceCheckpoints = race.checkpoints.filter(
    (cp) => cp.raceDistanceId === selectedDistanceId
  );
  const totalDistanceKm = activeDistance?.distanceKm ?? 1;

  const finishedEntries = leaderboard.filter((e) => e.finishTimeMs !== null);
  const leaderTimeMs = finishedEntries[0]?.finishTimeMs ?? null;
  const showPodium =
    viewMode === 'leaderboard' && !search.trim() && finishedEntries.length >= 2;
  const podiumEntries = finishedEntries.slice(0, 3);

  return (
    <div className="space-y-6">
      <Link
        to="/"
        className="inline-flex items-center gap-1.5 text-sm font-medium text-slate-400 hover:text-emerald-400"
      >
        <ArrowLeft className="h-4 w-4" /> All Bulgarian Races
      </Link>

      {/* Race Header */}
      <div className="relative overflow-hidden rounded-2xl border border-slate-800 bg-gradient-to-br from-[#131d2e] to-[#0d1421] p-6 shadow-xl">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex flex-wrap items-center gap-2">
            <StatusBadge status={race.status} />
            <SurfaceBadge surface={race.surface} label={race.surfaceBadge} />
            {race.organizerName && (
              <span className="text-xs font-medium text-slate-400">by {race.organizerName}</span>
            )}
          </div>
          <div className="flex flex-wrap gap-2">
            {race.registrationUrl && (
              <a
                href={race.registrationUrl}
                target="_blank"
                rel="noreferrer"
                className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-[#080d16] px-3 py-1.5 text-xs font-semibold text-slate-200 hover:border-slate-500"
              >
                Official Site <ExternalLink className="h-3.5 w-3.5" />
              </a>
            )}
            <Link
              to={`/timing?race=${race.slug}`}
              className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-500/15 px-3 py-1.5 text-xs font-bold text-emerald-300 ring-1 ring-emerald-500/30 hover:bg-emerald-500/25"
            >
              <Radio className="h-3.5 w-3.5" /> Open Timing Tool
            </Link>
          </div>
        </div>

        <h1 className="mt-3 text-2xl font-extrabold text-white sm:text-3xl">{race.name}</h1>

        <div className="mt-2.5 flex flex-wrap items-center gap-x-5 gap-y-1.5 text-sm text-slate-400">
          <span className="inline-flex items-center gap-1.5">
            <MapPin className="h-4 w-4 text-slate-500" />
            {race.city}
            {race.region && race.region !== race.city ? `, ${race.region}` : ''}
          </span>
          <span className="inline-flex items-center gap-1.5">
            <Calendar className="h-4 w-4 text-slate-500" />
            {new Date(race.startDate).toLocaleString('bg-BG', {
              day: '2-digit',
              month: 'short',
              year: 'numeric',
              hour: '2-digit',
              minute: '2-digit',
            })}
          </span>
          {activeDistance && (
            <>
              <span className="inline-flex items-center gap-1 text-amber-300">
                <Mountain className="h-4 w-4" /> +{activeDistance.elevationGainM}m
              </span>
              <span className="inline-flex items-center gap-1 text-emerald-300">
                <Flame className="h-4 w-4" /> Effort Index {activeDistance.difficultyIndex}
              </span>
            </>
          )}
        </div>

        {/* Distance Tabs */}
        {race.distances.length > 0 && (
          <div className="mt-5 flex flex-wrap gap-2 border-t border-slate-800/90 pt-4">
            {race.distances.map((dist) => (
              <button
                key={dist.id}
                onClick={() => setSelectedDistanceId(dist.id)}
                className={`rounded-xl px-3.5 py-2 text-xs font-bold transition ${
                  selectedDistanceId === dist.id
                    ? 'bg-emerald-500 text-slate-950 shadow-md shadow-emerald-500/20'
                    : 'bg-[#080d16] text-slate-300 ring-1 ring-slate-700/80 hover:ring-slate-500'
                }`}
              >
                {dist.label}
              </button>
            ))}
          </div>
        )}
      </div>

      {/* Mode Switch + Filters */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="inline-flex rounded-xl border border-slate-800 bg-[#111927] p-1">
          <button
            onClick={() => setViewMode('live')}
            className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-1.5 text-xs font-bold transition ${
              viewMode === 'live'
                ? 'bg-emerald-500 text-slate-950'
                : 'text-slate-400 hover:text-slate-200'
            }`}
          >
            <Radio className="h-3.5 w-3.5" />
            Live Checkpoints
          </button>
          <button
            onClick={() => setViewMode('leaderboard')}
            className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-1.5 text-xs font-bold transition ${
              viewMode === 'leaderboard'
                ? 'bg-emerald-500 text-slate-950'
                : 'text-slate-400 hover:text-slate-200'
            }`}
          >
            <Trophy className="h-3.5 w-3.5" />
            Official Leaderboard
          </button>
        </div>

        {viewMode === 'leaderboard' && (
          <div className="flex flex-wrap items-center gap-2">
            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-500" />
              <input
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Find runner, bib, club..."
                className="w-56 rounded-xl border border-slate-700/80 bg-[#111927] py-1.5 pl-9 pr-3 text-sm text-white placeholder-slate-500 outline-none focus:border-emerald-500/60"
              />
            </div>
            {['', 'M', 'F'].map((g) => (
              <button
                key={g}
                onClick={() => setGenderFilter(g)}
                className={`rounded-lg px-3 py-1.5 text-xs font-bold transition ${
                  genderFilter === g
                    ? 'bg-slate-100 text-slate-950'
                    : 'border border-slate-700 bg-[#111927] text-slate-300'
                }`}
              >
                {g === '' ? 'All' : g === 'M' ? 'Men' : 'Women'}
              </button>
            ))}
          </div>
        )}
      </div>

      {/* LIVE VIEW */}
      {viewMode === 'live' ? (
        <div className="space-y-4">
          {/* Course Checkpoint Stepper */}
          {distanceCheckpoints.length > 0 && (
            <div className="rounded-2xl border border-slate-800 bg-[#111927] p-4">
              <div className="mb-3 flex items-center justify-between text-xs">
                <span className="flex items-center gap-1.5 font-bold uppercase tracking-wider text-slate-400">
                  <Flag className="h-3.5 w-3.5 text-emerald-400" />
                  Course Checkpoints ({activeDistance?.label})
                </span>
                <span className="inline-flex items-center gap-1.5 font-semibold text-emerald-400">
                  <span className="h-2 w-2 animate-pulse rounded-full bg-emerald-400" />
                  Live polling (5s)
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
                          ? 'border-emerald-500/40 bg-emerald-500/10'
                          : 'border-slate-800 bg-[#0a101b]'
                      }`}
                    >
                      <div className="flex items-center justify-between text-[11px] font-bold text-slate-400">
                        <span>CP {cp.orderIndex}</span>
                        <span className="font-mono-time text-amber-300">{cp.distanceKm} km</span>
                      </div>
                      <div className="mt-1 truncate text-xs font-bold text-white">{cp.name}</div>
                      <div className="mt-1 text-[11px] text-slate-400">
                        {runnersAtCp > 0 ? (
                          <span className="font-semibold text-emerald-300">
                            {runnersAtCp} runner{runnersAtCp > 1 ? 's' : ''} here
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

          {/* Live Standings Table */}
          <div className="overflow-hidden rounded-2xl border border-slate-800 bg-[#111927]">
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-slate-800 bg-[#0b1220] text-xs uppercase tracking-wider text-slate-400">
                  <tr>
                    <th className="px-4 py-3">#</th>
                    <th className="px-4 py-3">Runner</th>
                    <th className="px-4 py-3">Course Progress</th>
                    <th className="px-4 py-3 text-right">Elapsed</th>
                    <th className="px-4 py-3 text-right">Pace</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/70">
                  {liveStandings.length === 0 ? (
                    <tr>
                      <td colSpan={5} className="px-4 py-10 text-center text-slate-400">
                        No live splits recorded yet for this distance. Use{' '}
                        <Link
                          to={`/timing?race=${race.slug}`}
                          className="font-semibold text-emerald-400 underline"
                        >
                          Timing Hub
                        </Link>{' '}
                        to record a checkpoint split.
                      </td>
                    </tr>
                  ) : (
                    liveStandings.map((row) => {
                      const pct = Math.min(
                        100,
                        Math.round((row.lastCheckpointKm / totalDistanceKm) * 100)
                      );
                      return (
                        <tr key={`${row.bibNumber}-${row.liveRank}`} className="hover:bg-slate-800/40">
                          <td className="px-4 py-3.5 font-mono-time font-extrabold text-emerald-400">
                            {row.liveRank}
                          </td>
                          <td className="px-4 py-3.5">
                            <div className="flex items-center gap-2">
                              <span className="rounded bg-slate-800 px-1.5 py-0.5 font-mono-time text-xs text-slate-300">
                                #{row.bibNumber}
                              </span>
                              <span className="font-bold text-white">{row.runnerName}</span>
                            </div>
                            <div className="mt-0.5 text-xs text-slate-400">
                              {row.gender} {row.club ? `• ${row.club}` : ''}
                            </div>
                          </td>
                          <td className="min-w-[200px] px-4 py-3.5">
                            <div className="flex items-center justify-between text-xs">
                              <span className="font-semibold text-amber-300">
                                {row.lastCheckpointName}
                              </span>
                              <span className="font-mono-time text-slate-400">
                                {row.lastCheckpointKm} km ({pct}%)
                              </span>
                            </div>
                            <div className="mt-1.5 h-1.5 w-full overflow-hidden rounded-full bg-slate-800">
                              <div
                                className="h-full rounded-full bg-gradient-to-r from-emerald-500 to-teal-300"
                                style={{ width: `${pct}%` }}
                              />
                            </div>
                          </td>
                          <td className="px-4 py-3.5 text-right font-mono-time font-bold text-white">
                            {row.elapsedFormatted}
                          </td>
                          <td className="px-4 py-3.5 text-right font-mono-time text-emerald-300">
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
        /* OFFICIAL LEADERBOARD VIEW */
        <div className="space-y-4">
          {/* Top 3 Podium Strip */}
          {showPodium && (
            <div className="grid gap-3 sm:grid-cols-3">
              {podiumEntries.map((entry, idx) => {
                const medalStyle =
                  idx === 0
                    ? 'border-amber-400/40 bg-gradient-to-b from-amber-500/15 to-[#111927]'
                    : idx === 1
                      ? 'border-slate-400/30 bg-gradient-to-b from-slate-400/10 to-[#111927]'
                      : 'border-amber-700/40 bg-gradient-to-b from-amber-700/15 to-[#111927]';
                const badgeColor =
                  idx === 0
                    ? 'text-amber-300'
                    : idx === 1
                      ? 'text-slate-200'
                      : 'text-amber-500';
                return (
                  <Link
                    key={entry.resultId}
                    to={`/runners/${entry.runnerSlug}`}
                    className={`rounded-2xl border p-4 transition hover:brightness-110 ${medalStyle}`}
                  >
                    <div className="flex items-center justify-between">
                      <span className={`inline-flex items-center gap-1 text-xs font-extrabold ${badgeColor}`}>
                        <Medal className="h-4 w-4" /> #{entry.overallRank} Place
                      </span>
                      <span className="font-mono-time text-xs text-slate-400">
                        {entry.bibNumber ? `#${entry.bibNumber}` : ''}
                      </span>
                    </div>
                    <div className="mt-2 truncate text-base font-extrabold text-white">
                      {entry.runnerName}
                    </div>
                    <div className="text-xs text-slate-400">
                      {entry.club ?? entry.category ?? entry.gender}
                    </div>
                    <div className="mt-3 flex items-baseline justify-between border-t border-slate-800/80 pt-2.5">
                      <span className="font-mono-time text-xl font-extrabold text-white">
                        {entry.finishTimeFormatted}
                      </span>
                      <span className="font-mono-time text-xs font-semibold text-emerald-300">
                        {entry.pacePerKm} /km
                      </span>
                    </div>
                  </Link>
                );
              })}
            </div>
          )}

          {/* Full Table */}
          <div className="overflow-hidden rounded-2xl border border-slate-800 bg-[#111927]">
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-slate-800 bg-[#0b1220] text-xs uppercase tracking-wider text-slate-400">
                  <tr>
                    <th className="px-4 py-3">Rank</th>
                    <th className="px-4 py-3">Bib</th>
                    <th className="px-4 py-3">Runner</th>
                    <th className="px-4 py-3">Cat / Gen</th>
                    <th className="px-4 py-3 text-right">Time</th>
                    <th className="px-4 py-3 text-right">Gap</th>
                    <th className="px-4 py-3 text-right">Pace</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/70">
                  {leaderboard.length === 0 ? (
                    <tr>
                      <td colSpan={7} className="px-4 py-10 text-center text-slate-400">
                        No results recorded for this distance yet. Import CSV results in{' '}
                        <Link
                          to={`/timing?race=${race.slug}`}
                          className="font-semibold text-emerald-400 underline"
                        >
                          Timing Hub
                        </Link>
                        .
                      </td>
                    </tr>
                  ) : (
                    leaderboard.map((row) => (
                      <tr key={row.resultId} className="hover:bg-slate-800/40">
                        <td className="px-4 py-3 font-mono-time font-bold">
                          {row.overallRank ? (
                            <span
                              className={
                                row.overallRank === 1
                                  ? 'text-amber-400'
                                  : row.overallRank === 2
                                    ? 'text-slate-200'
                                    : row.overallRank === 3
                                      ? 'text-amber-600'
                                      : 'text-slate-400'
                              }
                            >
                              {row.overallRank}
                            </span>
                          ) : (
                            <span className="text-xs uppercase text-slate-500">{row.status}</span>
                          )}
                        </td>
                        <td className="px-4 py-3 font-mono-time text-slate-400">
                          {row.bibNumber ? `#${row.bibNumber}` : '—'}
                        </td>
                        <td className="px-4 py-3">
                          <Link
                            to={`/runners/${row.runnerSlug}`}
                            className="font-semibold text-white hover:text-emerald-400"
                          >
                            {row.runnerName}
                          </Link>
                          {row.club && <div className="text-xs text-slate-400">{row.club}</div>}
                        </td>
                        <td className="px-4 py-3 text-xs text-slate-300">
                          <div>{row.category ?? row.gender}</div>
                          {row.genderRank && (
                            <div className="text-slate-500">
                              {row.gender} #{row.genderRank}
                            </div>
                          )}
                        </td>
                        <td className="px-4 py-3 text-right font-mono-time font-bold text-white">
                          {row.finishTimeFormatted ?? '—'}
                        </td>
                        <td className="px-4 py-3 text-right font-mono-time text-xs text-slate-400">
                          {row.finishTimeMs !== null && leaderTimeMs !== null
                            ? formatGapMs(row.finishTimeMs - leaderTimeMs)
                            : '—'}
                        </td>
                        <td className="px-4 py-3 text-right font-mono-time text-emerald-300">
                          {row.pacePerKm ? `${row.pacePerKm} /km` : '—'}
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
