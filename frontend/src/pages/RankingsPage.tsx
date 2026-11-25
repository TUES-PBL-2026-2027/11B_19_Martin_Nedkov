import { ArrowRightLeft, Award, ChevronLeft, ChevronRight, Search, Trophy } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api/client';
import type { RankingEntry } from '../types/api';

const DISCIPLINES = [
  { key: 'all', label: 'All Distances' },
  { key: '5k', label: '5 km' },
  { key: '10k', label: '10 km' },
  { key: 'half', label: 'Half Marathon' },
  { key: 'marathon', label: 'Marathon' },
  { key: 'trail', label: 'Trail & Ultra' },
];

const EQUIV_OPTIONS = [
  { key: '5k', label: '5 km' },
  { key: '10k', label: '10 km' },
  { key: 'half', label: '21.1 km' },
  { key: 'marathon', label: '42.2 km' },
  { key: '100k', label: '100 km' },
];

const PAGE_SIZE = 50;

function formatShortClock(raw: string): string {
  const parts = raw.split(':');
  if (parts.length === 3 && parts[0] === '00') {
    return `${parts[1]}:${parts[2]}`;
  }
  return raw;
}

function tierBadgeClass(tier: string): string {
  switch (tier) {
    case 'World Class':
    case 'Elite':
      return 'bg-amber-50 text-[#B45309] ring-amber-200';
    case 'National':
      return 'bg-orange-50 text-[#FC4C02] ring-orange-200';
    case 'Competitive':
      return 'bg-emerald-50 text-[#15803D] ring-emerald-200';
    default:
      return 'bg-neutral-100 text-neutral-600 ring-neutral-200';
  }
}

export function RankingsPage() {
  const [entries, setEntries] = useState<RankingEntry[]>([]);
  const [discipline, setDiscipline] = useState('all');
  const [gender, setGender] = useState('');
  const [equivDistance, setEquivDistance] = useState('10k');
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(1);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setPage(1);
  }, [discipline, gender, equivDistance, search]);

  useEffect(() => {
    let active = true;
    const timer = setTimeout(async () => {
      setLoading(true);
      setError(null);
      try {
        const data = await api.getRankings({
          discipline,
          gender: gender || undefined,
          equivDistance,
          q: search.trim() || undefined,
          limit: 200,
        });
        if (active) setEntries(data);
      } catch (err) {
        if (active) setError(err instanceof Error ? err.message : 'Failed to load rankings');
      } finally {
        if (active) setLoading(false);
      }
    }, 180);

    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [discipline, gender, equivDistance, search]);

  const totalPages = Math.max(1, Math.ceil(entries.length / PAGE_SIZE));
  const safePage = Math.min(page, totalPages);
  const pagedEntries = entries.slice((safePage - 1) * PAGE_SIZE, safePage * PAGE_SIZE);
  const equivLabel = EQUIV_OPTIONS.find((o) => o.key === equivDistance)?.label ?? '10 km';

  return (
    <div className="space-y-5">
      {/* Header Row */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div className="flex items-center gap-2.5">
          <h1 className="text-xl font-extrabold tracking-tight text-neutral-900 sm:text-[28px]">
            Bulgarian Rankings
          </h1>
          <span className="rounded-full bg-neutral-200/70 px-2.5 py-0.5 text-[11px] font-bold text-neutral-600">
            Last 3 years
          </span>
        </div>

        <Link
          to="/calculator"
          className="inline-flex items-center justify-center gap-1.5 rounded-xl border border-neutral-200 bg-white px-3.5 py-2 text-xs font-bold text-neutral-800 shadow-[0_1px_2px_rgba(0,0,0,0.04)] transition hover:border-[#FC4C02]/50 hover:text-[#FC4C02]"
        >
          <ArrowRightLeft className="h-3.5 w-3.5 text-[#FC4C02]" />
          Index &amp; ♂/♀ Converter
        </Link>
      </div>

      {/* Filters Card */}
      <div className="overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
        {/* Discipline Horizontal Tabs */}
        <div className="no-scrollbar flex flex-nowrap items-center gap-4 overflow-x-auto border-b border-neutral-200 px-3.5 pt-2 sm:gap-6 sm:px-5">
          {DISCIPLINES.map((d) => {
            const active = discipline === d.key;
            return (
              <button
                key={d.key}
                type="button"
                onClick={() => setDiscipline(d.key)}
                className={`shrink-0 border-b-2 pb-2.5 pt-1.5 text-sm font-bold transition ${
                  active
                    ? 'border-[#FC4C02] text-neutral-900'
                    : 'border-transparent text-neutral-500 hover:text-neutral-800'
                }`}
              >
                {d.label}
              </button>
            );
          })}
        </div>

        {/* Gender + Equiv Target + Search */}
        <div className="flex flex-col gap-2.5 bg-neutral-50/70 p-3.5 sm:flex-row sm:items-center sm:justify-between sm:px-5">
          <div className="flex flex-wrap items-center gap-2">
            <div className="grid flex-1 grid-cols-3 gap-1 rounded-xl bg-neutral-200/60 p-0.5 sm:flex sm:flex-none">
              {[
                { key: '', label: 'All (Index)' },
                { key: 'M', label: '♂ Men' },
                { key: 'F', label: '♀ Women' },
              ].map((g) => (
                <button
                  key={g.key}
                  type="button"
                  onClick={() => setGender(g.key)}
                  className={`rounded-lg px-3 py-1.5 text-xs font-bold transition ${
                    gender === g.key
                      ? 'bg-white text-neutral-900 shadow-xs'
                      : 'text-neutral-600 hover:text-neutral-900'
                  }`}
                >
                  {g.label}
                </button>
              ))}
            </div>

            <div className="flex items-center gap-1.5 rounded-xl border border-neutral-200 bg-white px-2.5 py-1.5 text-xs">
              <span className="font-semibold text-neutral-500">Equiv:</span>
              <select
                value={equivDistance}
                onChange={(e) => setEquivDistance(e.target.value)}
                className="bg-transparent font-bold text-neutral-900 outline-none"
              >
                {EQUIV_OPTIONS.map((opt) => (
                  <option key={opt.key} value={opt.key}>
                    {opt.label}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className="relative w-full sm:w-60">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-neutral-400" />
            <input
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search runner or club..."
              className="w-full rounded-xl border border-neutral-200 bg-white py-2 pl-8 pr-3 text-xs text-neutral-900 placeholder-neutral-400 outline-none focus:border-[#FC4C02] sm:py-1.5"
            />
          </div>
        </div>
      </div>

      {error && (
        <div className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
          {error}
        </div>
      )}

      {/* Rankings Table / Mobile Cards */}
      {loading ? (
        <div className="space-y-2.5">
          {[1, 2, 3, 4, 5, 6].map((n) => (
            <div
              key={n}
              className="h-16 animate-pulse rounded-2xl border border-neutral-200 bg-white"
            />
          ))}
        </div>
      ) : entries.length === 0 ? (
        <div className="rounded-2xl border border-neutral-200 bg-white p-10 text-center text-sm text-neutral-500">
          No ranked finishes found for these filters.
        </div>
      ) : (
        <div className="overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
          {/* Mobile Zero-Scroll Cards */}
          <div className="divide-y divide-neutral-100 sm:hidden">
            {pagedEntries.map((row) => (
              <Link
                key={`${row.runnerSlug}-m`}
                to={`/runners/${row.runnerSlug}`}
                className="flex items-center justify-between gap-2.5 px-3.5 py-3 active:bg-neutral-50"
              >
                <div className="flex min-w-0 items-center gap-2.5">
                  <span
                    className={`flex h-7 w-7 shrink-0 items-center justify-center rounded-lg font-mono-time text-xs font-extrabold ${
                      row.rank === 1
                        ? 'bg-amber-100 text-[#B45309]'
                        : row.rank <= 3
                          ? 'bg-neutral-200 text-neutral-900'
                          : 'bg-neutral-100 text-neutral-500'
                    }`}
                  >
                    {row.rank}
                  </span>
                  <div className="min-w-0">
                    <div className="flex items-center gap-1.5">
                      <span className="truncate text-sm font-bold text-neutral-900">
                        {row.runnerName}
                      </span>
                      <span
                        className={`shrink-0 text-xs font-extrabold ${
                          row.gender === 'F' ? 'text-rose-600' : 'text-sky-600'
                        }`}
                      >
                        {row.gender === 'F' ? '♀' : '♂'}
                      </span>
                    </div>
                    <div className="truncate text-[11px] text-neutral-500">
                      {row.distanceLabel} · {formatShortClock(row.finishTimeFormatted)} ·{' '}
                      {row.racesLast3Years} race{row.racesLast3Years > 1 ? 's' : ''}
                    </div>
                    <div className="mt-0.5 flex items-center gap-2 font-mono-time text-[10px] text-neutral-500">
                      <span>
                        {row.gender === 'F' ? '♂' : '♀'}{' '}
                        {formatShortClock(row.oppositeGenderEquivFormatted)}
                      </span>
                      <span>·</span>
                      <span>
                        {equivLabel}: {formatShortClock(row.targetDistanceEquivFormatted)}
                      </span>
                    </div>
                  </div>
                </div>

                <div className="shrink-0 text-right">
                  <div className="font-mono-time text-sm font-extrabold text-[#FC4C02]">
                    {row.performancePct.toFixed(1)}%
                  </div>
                  <div className="font-mono-time text-[11px] font-semibold text-neutral-500">
                    {row.indexPoints} pts
                  </div>
                </div>
              </Link>
            ))}
          </div>

          {/* Desktop Editorial Table */}
          <div className="hidden overflow-x-auto sm:block">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-neutral-200 bg-neutral-50 text-[11px] font-bold uppercase tracking-wider text-neutral-500">
                <tr>
                  <th className="px-4 py-3">#</th>
                  <th className="px-4 py-3">Runner</th>
                  <th className="px-4 py-3">Best Performance (3y)</th>
                  <th className="px-4 py-3 text-right">Index (%Top10)</th>
                  <th className="px-4 py-3 text-right">♂ / ♀ Equiv</th>
                  <th className="px-4 py-3 text-right">{equivLabel} Equiv</th>
                  <th className="px-4 py-3 text-right">Races</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {pagedEntries.map((row) => (
                  <tr key={row.runnerSlug} className="hover:bg-neutral-50">
                    <td className="px-4 py-3 font-mono-time text-xs font-extrabold">
                      <span
                        className={
                          row.rank === 1
                            ? 'text-[#B45309]'
                            : row.rank <= 3
                              ? 'text-neutral-900'
                              : 'text-neutral-500'
                        }
                      >
                        {row.rank}
                      </span>
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex items-center gap-1.5">
                        <Link
                          to={`/runners/${row.runnerSlug}`}
                          className="font-bold text-neutral-900 hover:text-[#FC4C02]"
                        >
                          {row.runnerName}
                        </Link>
                        <span
                          className={`text-xs font-extrabold ${
                            row.gender === 'F' ? 'text-rose-600' : 'text-sky-600'
                          }`}
                        >
                          {row.gender === 'F' ? '♀' : '♂'}
                        </span>
                      </div>
                      {(row.club || row.city) && (
                        <div className="text-xs text-neutral-500">
                          {[row.club, row.city].filter(Boolean).join(' · ')}
                        </div>
                      )}
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex items-center gap-2">
                        <span className="font-mono-time font-bold text-neutral-900">
                          {formatShortClock(row.finishTimeFormatted)}
                        </span>
                        <span className="rounded bg-neutral-100 px-1.5 py-0.5 font-mono-time text-[11px] font-semibold text-neutral-700">
                          {row.distanceLabel}
                        </span>
                      </div>
                      <Link
                        to={`/races/${row.bestRaceSlug}`}
                        className="mt-0.5 block max-w-[260px] truncate text-xs text-neutral-500 hover:text-[#FC4C02]"
                      >
                        {row.bestRaceName}
                      </Link>
                    </td>
                    <td className="px-4 py-3 text-right">
                      <div className="font-mono-time font-extrabold text-[#FC4C02]">
                        {row.performancePct.toFixed(1)}%
                      </div>
                      <div className="mt-0.5 flex items-center justify-end gap-1.5">
                        <span className="font-mono-time text-[11px] text-neutral-500">
                          {row.indexPoints} pts
                        </span>
                        <span
                          className={`rounded-full px-1.5 py-0.5 text-[10px] font-bold ring-1 ${tierBadgeClass(
                            row.tier
                          )}`}
                        >
                          {row.tier}
                        </span>
                      </div>
                    </td>
                    <td className="px-4 py-3 text-right font-mono-time text-xs font-semibold text-neutral-700">
                      <span className={row.gender === 'F' ? 'text-sky-700' : 'text-rose-700'}>
                        {row.gender === 'F' ? '♂' : '♀'}{' '}
                        {formatShortClock(row.oppositeGenderEquivFormatted)}
                      </span>
                    </td>
                    <td className="px-4 py-3 text-right font-mono-time text-xs font-bold text-neutral-900">
                      {formatShortClock(row.targetDistanceEquivFormatted)}
                    </td>
                    <td className="px-4 py-3 text-right font-mono-time text-xs text-neutral-500">
                      {row.racesLast3Years}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          {/* Pagination */}
          {entries.length > PAGE_SIZE && (
            <div className="flex items-center justify-between border-t border-neutral-200 bg-neutral-50 px-4 py-3 text-xs text-neutral-600">
              <span>
                {(safePage - 1) * PAGE_SIZE + 1}–{Math.min(safePage * PAGE_SIZE, entries.length)} of{' '}
                {entries.length} runners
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
      )}

      {/* Scoring Footnote */}
      <div className="flex flex-wrap items-center justify-between gap-2 rounded-2xl border border-neutral-200 bg-white px-4 py-3 text-xs text-neutral-500">
        <span className="inline-flex items-center gap-1.5">
          <Trophy className="h-3.5 w-3.5 text-[#FC4C02]" />
          Ranked by % of World Top-10 average per gender (with trail elevation effort-km adjustment)
          over the last 3 years.
        </span>
        <Link
          to="/calculator"
          className="inline-flex items-center gap-1 font-bold text-[#FC4C02] hover:underline"
        >
          <Award className="h-3.5 w-3.5" /> Try the Index Converter
        </Link>
      </div>
    </div>
  );
}
