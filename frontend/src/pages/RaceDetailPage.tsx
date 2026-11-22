import {
  ArrowLeft,
  Calendar,
  ExternalLink,
  Flame,
  MapPin,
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
          setSelectedDistanceId(detail.distances[0].id);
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

    // Auto-refresh every 5 seconds in Live mode (SofaScore style)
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
    return <div className="h-64 animate-pulse rounded-2xl border border-slate-800 bg-[#131c2b]" />;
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

  return (
    <div className="space-y-6">
      <Link to="/" className="inline-flex items-center gap-1.5 text-sm font-medium text-slate-400 hover:text-emerald-400">
        <ArrowLeft className="h-4 w-4" /> All Bulgarian Races
      </Link>

      {/* Hero card */}
      <div className="rounded-2xl border border-slate-800 bg-[#131c2b] p-6 shadow-xl">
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
                className="inline-flex items-center gap-1.5 rounded-lg bg-slate-800 px-3 py-1.5 text-xs font-semibold text-slate-200 hover:bg-slate-700"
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

        <div className="mt-2 flex flex-wrap items-center gap-x-5 gap-y-1.5 text-sm text-slate-400">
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
          <div className="mt-5 flex flex-wrap gap-2 border-t border-slate-800 pt-4">
            {race.distances.map((dist) => (
              <button
                key={dist.id}
                onClick={() => setSelectedDistanceId(dist.id)}
                className={`rounded-xl px-3.5 py-2 text-xs font-bold transition ${
                  selectedDistanceId === dist.id
                    ? 'bg-emerald-500 text-slate-950 shadow-md shadow-emerald-500/20'
                    : 'bg-[#0b111b] text-slate-300 ring-1 ring-slate-700 hover:ring-slate-500'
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
        <div className="inline-flex rounded-xl border border-slate-800 bg-[#131c2b] p-1">
          <button
            onClick={() => setViewMode('live')}
            className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-1.5 text-xs font-bold transition ${
              viewMode === 'live'
                ? 'bg-emerald-500/20 text-emerald-300'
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
                ? 'bg-emerald-500/20 text-emerald-300'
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
                className="w-56 rounded-xl border border-slate-700/80 bg-[#131c2b] py-1.5 pl-9 pr-3 text-sm text-white placeholder-slate-500 outline-none focus:border-emerald-500/60"
              />
            </div>
            {['', 'M', 'F'].map((g) => (
              <button
                key={g}
                onClick={() => setGenderFilter(g)}
                className={`rounded-lg px-3 py-1.5 text-xs font-bold transition ${
                  genderFilter === g
                    ? 'bg-slate-100 text-slate-950'
                    : 'border border-slate-700 bg-[#131c2b] text-slate-300'
                }`}
              >
                {g === '' ? 'All' : g === 'M' ? 'Men' : 'Women'}
              </button>
            ))}
          </div>
        )}
      </div>

      {/* Tables */}
      {viewMode === 'live' ? (
        <div className="overflow-hidden rounded-2xl border border-slate-800 bg-[#131c2b]">
          <div className="flex items-center justify-between border-b border-slate-800 px-4 py-3 text-xs text-slate-400">
            <span className="inline-flex items-center gap-1.5 font-semibold text-emerald-400">
              <span className="h-2 w-2 animate-pulse rounded-full bg-emerald-400" />
              Auto-updating every 5s from PostgreSQL live view
            </span>
            <span>{liveStandings.length} active runners</span>
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-800 bg-[#0d1522] text-xs uppercase tracking-wider text-slate-400">
                <tr>
                  <th className="px-4 py-3">#</th>
                  <th className="px-4 py-3">Bib</th>
                  <th className="px-4 py-3">Runner</th>
                  <th className="px-4 py-3">Last Checkpoint</th>
                  <th className="px-4 py-3 text-right">Elapsed</th>
                  <th className="px-4 py-3 text-right">Pace</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/70">
                {liveStandings.length === 0 ? (
                  <tr>
                    <td colSpan={6} className="px-4 py-10 text-center text-slate-400">
                      No live splits recorded yet for this distance. Use{' '}
                      <Link to={`/timing?race=${race.slug}`} className="text-emerald-400 underline">
                        Timing Hub
                      </Link>{' '}
                      to record a checkpoint split!
                    </td>
                  </tr>
                ) : (
                  liveStandings.map((row) => (
                    <tr key={`${row.bibNumber}-${row.liveRank}`} className="hover:bg-slate-800/40">
                      <td className="px-4 py-3 font-mono-time font-bold text-emerald-400">
                        {row.liveRank}
                      </td>
                      <td className="px-4 py-3 font-mono-time text-slate-300">#{row.bibNumber}</td>
                      <td className="px-4 py-3">
                        <div className="font-semibold text-white">{row.runnerName}</div>
                        <div className="text-xs text-slate-400">
                          {row.gender} {row.club ? `• ${row.club}` : ''}
                        </div>
                      </td>
                      <td className="px-4 py-3">
                        <span className="rounded-md bg-amber-500/15 px-2 py-0.5 text-xs font-semibold text-amber-300">
                          {row.lastCheckpointName} ({row.lastCheckpointKm} km)
                        </span>
                      </td>
                      <td className="px-4 py-3 text-right font-mono-time font-bold text-white">
                        {row.elapsedFormatted}
                      </td>
                      <td className="px-4 py-3 text-right font-mono-time text-slate-300">
                        {row.currentPacePerKm ? `${row.currentPacePerKm} /km` : '—'}
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      ) : (
        <div className="overflow-hidden rounded-2xl border border-slate-800 bg-[#131c2b]">
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-800 bg-[#0d1522] text-xs uppercase tracking-wider text-slate-400">
                <tr>
                  <th className="px-4 py-3">Rank</th>
                  <th className="px-4 py-3">Bib</th>
                  <th className="px-4 py-3">Runner</th>
                  <th className="px-4 py-3">Cat / Gen</th>
                  <th className="px-4 py-3 text-right">Time</th>
                  <th className="px-4 py-3 text-right">Pace</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/70">
                {leaderboard.length === 0 ? (
                  <tr>
                    <td colSpan={6} className="px-4 py-10 text-center text-slate-400">
                      No results recorded yet. Import CSV results in{' '}
                      <Link to={`/timing?race=${race.slug}`} className="text-emerald-400 underline">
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
      )}
    </div>
  );
}
