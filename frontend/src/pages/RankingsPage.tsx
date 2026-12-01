import { Calculator, Loader2, Medal, RotateCcw, Search, Trophy, X } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { api } from '../api/client';
import { LoadingNotice } from '../components/LoadingNotice';
import type { RankingCategoryKey, RankingsResponse } from '../types/api';
import { readCache, writeCache } from '../utils/apiCache';
import { usePageMeta } from '../utils/seo';

const CATEGORY_TABS: Array<{ key: RankingCategoryKey; label: string }> = [
  { key: '5k', label: '5K' },
  { key: '10k', label: '10K' },
  { key: 'half', label: 'Half Marathon' },
  { key: 'marathon', label: 'Marathon' },
  { key: '50k', label: '50K Ultra' },
  { key: '100k', label: '100K Ultra' },
];

const YEAR_PILLS = ['All', '2026', '2025', '2024', '2023', '2022'];

const CONVERTER_DISTANCES = [
  { label: '5K', km: 5, menWrSec: 769, womenWrSec: 834 },
  { label: '10K', km: 10, menWrSec: 1584, womenWrSec: 1726 },
  { label: 'Half Marathon', km: 21.0975, menWrSec: 3402, womenWrSec: 3772 },
  { label: 'Marathon', km: 42.195, menWrSec: 7235, womenWrSec: 7796 },
];

function isValidCategory(raw: string | null): raw is RankingCategoryKey {
  return CATEGORY_TABS.some((c) => c.key === raw);
}

function parseTimeToSeconds(raw: string): number | null {
  const cleaned = raw.trim();
  if (!cleaned) return null;
  const parts = cleaned.split(':').map((p) => p.trim());
  if (parts.some((p) => !/^\d+$/.test(p))) return null;
  if (parts.length === 2) {
    const mins = Number(parts[0]);
    const secs = Number(parts[1]);
    if (secs >= 60) return null;
    const total = mins * 60 + secs;
    return total > 0 ? total : null;
  }
  if (parts.length === 3) {
    const hrs = Number(parts[0]);
    const mins = Number(parts[1]);
    const secs = Number(parts[2]);
    if (mins >= 60 || secs >= 60) return null;
    const total = hrs * 3600 + mins * 60 + secs;
    return total > 0 ? total : null;
  }
  return null;
}

function formatSecondsAsClock(totalSeconds: number): string {
  const rounded = Math.max(1, Math.round(totalSeconds));
  const hrs = Math.floor(rounded / 3600);
  const mins = Math.floor((rounded % 3600) / 60);
  const secs = rounded % 60;
  return `${String(hrs).padStart(2, '0')}:${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
}

function formatSecondsAsPace(totalSeconds: number, distanceKm: number): string {
  const secPerKm = Math.round(totalSeconds / distanceKm);
  const mins = Math.floor(secPerKm / 60);
  const secs = secPerKm % 60;
  return `${mins}:${String(secs).padStart(2, '0')} /km`;
}

export function RankingsPage() {
  usePageMeta({
    title: 'Bulgarian Running Rankings & Records — RunHub Bulgaria',
    description:
      'All-time and annual Bulgarian running rankings across 5K, 10K, Half Marathon, Marathon, 50K, and 100K official finishes.',
    canonicalPath: '/rankings',
  });

  const [searchParams, setSearchParams] = useSearchParams();
  const rawCatParam = searchParams.get('category');
  const rawGenderParam = searchParams.get('gender');
  const rawYearParam = searchParams.get('year');

  const [category, setCategory] = useState<RankingCategoryKey>(
    isValidCategory(rawCatParam) ? rawCatParam : '5k'
  );
  const [gender, setGender] = useState<'M' | 'F'>(rawGenderParam === 'F' ? 'F' : 'M');
  const [year, setYear] = useState<string>(
    rawYearParam && YEAR_PILLS.includes(rawYearParam) ? rawYearParam : 'All'
  );
  const [showConverter, setShowConverter] = useState(false);
  const [filterQuery, setFilterQuery] = useState('');
  const [reloadTick, setReloadTick] = useState(0);

  const [convKm, setConvKm] = useState<number>(5);
  const [convTime, setConvTime] = useState<string>('00:20:00');
  const [convGender, setConvGender] = useState<'M' | 'F'>('M');

  const initialKey = `rankings:${category}|${gender}|${year}`;
  const initialCached = readCache<RankingsResponse>(initialKey, 1000 * 60 * 60 * 6, true);
  const [data, setData] = useState<RankingsResponse | null>(initialCached);
  const [loading, setLoading] = useState(!initialCached);
  const [refreshing, setRefreshing] = useState(Boolean(initialCached));
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const paramCat = searchParams.get('category');
    if (isValidCategory(paramCat) && paramCat !== category) {
      setCategory(paramCat);
    }
    const paramGender = searchParams.get('gender');
    if ((paramGender === 'M' || paramGender === 'F') && paramGender !== gender) {
      setGender(paramGender);
    }
    const paramYear = searchParams.get('year');
    if (paramYear && YEAR_PILLS.includes(paramYear) && paramYear !== year) {
      setYear(paramYear);
    }
  }, [searchParams, category, gender, year]);

  useEffect(() => {
    let active = true;
    const cacheKey = `rankings:${category}|${gender}|${year}`;
    const cached = readCache<RankingsResponse>(cacheKey, 1000 * 60 * 60 * 6, year === 'All');
    if (cached) {
      setData(cached);
      setLoading(false);
      setRefreshing(true);
    } else {
      setLoading(true);
      setRefreshing(false);
    }
    setError(null);

    const fetchRankings = async () => {
      try {
        const res = await api.getRankings({
          category,
          gender,
          year: year !== 'All' ? Number(year) : undefined,
          limit: 50,
        });
        if (active) {
          setData(res);
          writeCache(cacheKey, res, year === 'All');
        }
      } catch (err) {
        if (active && !cached) {
          setError(err instanceof Error ? err.message : 'Failed to load rankings');
        }
      } finally {
        if (active) {
          setLoading(false);
          setRefreshing(false);
        }
      }
    };

    void fetchRankings();
    return () => {
      active = false;
    };
  }, [category, gender, year, reloadTick]);

  const updateUrlParams = (nextCategory: RankingCategoryKey, nextGender: 'M' | 'F', nextYear: string) => {
    const nextParams = new URLSearchParams(searchParams);
    nextParams.set('category', nextCategory);
    nextParams.set('gender', nextGender);
    if (nextYear === 'All') {
      nextParams.delete('year');
    } else {
      nextParams.set('year', nextYear);
    }
    setSearchParams(nextParams, { replace: true });
  };

  const handleCategoryChange = (nextCategory: RankingCategoryKey) => {
    setCategory(nextCategory);
    updateUrlParams(nextCategory, gender, year);
  };

  const handleGenderChange = (nextGender: 'M' | 'F') => {
    setGender(nextGender);
    updateUrlParams(category, nextGender, year);
  };

  const handleYearChange = (nextYear: string) => {
    setYear(nextYear);
    updateUrlParams(category, gender, nextYear);
  };

  const entries = data?.entries ?? [];
  const normalizedFilter = filterQuery.trim().toLowerCase();
  const filteredEntries = normalizedFilter
    ? entries.filter((entry) =>
        [entry.runnerName, entry.club ?? '', entry.city ?? '', entry.raceName]
          .some((field) => field.toLowerCase().includes(normalizedFilter))
      )
    : entries;
  const podium = entries.slice(0, 3);

  const parsedSeconds = parseTimeToSeconds(convTime);
  const selectedDist =
    CONVERTER_DISTANCES.find((d) => d.km === convKm) ?? CONVERTER_DISTANCES[0];
  const oppositeGenderSeconds =
    parsedSeconds !== null
      ? convGender === 'M'
        ? parsedSeconds * (selectedDist.womenWrSec / selectedDist.menWrSec)
        : parsedSeconds * (selectedDist.menWrSec / selectedDist.womenWrSec)
      : null;

  return (
    <div className="space-y-5">
      {/* Header Row (No subtitle per UI standards) */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex items-center gap-2.5">
          <h1 className="text-xl font-extrabold tracking-tight text-neutral-900 sm:text-[28px]">
            Rankings & Records
          </h1>
          {refreshing && (
            <span className="inline-flex items-center gap-1.5 rounded-full bg-white px-2.5 py-0.5 text-[11px] font-semibold text-neutral-500 ring-1 ring-neutral-200">
              <Loader2 className="h-3 w-3 animate-spin text-[#FC4C02]" />
              Updating...
            </span>
          )}
        </div>

        <button
          type="button"
          onClick={() => setShowConverter((v) => !v)}
          className={`inline-flex items-center justify-center gap-1.5 rounded-xl border px-3.5 py-2 text-xs font-bold transition ${
            showConverter
              ? 'border-[#FC4C02] bg-orange-50 text-[#FC4C02]'
              : 'border-neutral-200 bg-white text-neutral-700 hover:border-neutral-300 hover:bg-neutral-50'
          }`}
        >
          <Calculator className="h-3.5 w-3.5" />
          Pace & Time Converter
        </button>
      </div>

      {/* Collapsible Equivalent Race Time Converter */}
      {showConverter && (
        <section className="rounded-2xl border border-neutral-200 bg-white p-4 shadow-[0_1px_2px_rgba(0,0,0,0.04)] sm:p-5">
          <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <h2 className="text-sm font-extrabold text-neutral-900">
              Equivalent Race Time Converter
            </h2>
            <div className="inline-flex w-fit rounded-lg bg-neutral-100 p-0.5">
              <button
                type="button"
                onClick={() => setConvGender('M')}
                className={`rounded-md px-3 py-1 text-xs font-bold transition ${
                  convGender === 'M' ? 'bg-white text-neutral-900 shadow-xs' : 'text-neutral-600'
                }`}
              >
                Men
              </button>
              <button
                type="button"
                onClick={() => setConvGender('F')}
                className={`rounded-md px-3 py-1 text-xs font-bold transition ${
                  convGender === 'F' ? 'bg-white text-neutral-900 shadow-xs' : 'text-neutral-600'
                }`}
              >
                Women
              </button>
            </div>
          </div>

          <div className="mt-3 grid gap-3 sm:grid-cols-3">
            <div>
              <label className="mb-1 block text-[11px] font-bold uppercase tracking-wider text-neutral-500">
                Distance
              </label>
              <select
                value={convKm}
                onChange={(e) => setConvKm(Number(e.target.value))}
                className="w-full rounded-xl border border-neutral-200 bg-[#F5F6F8] px-3 py-2 text-sm font-semibold text-neutral-900 outline-none focus:border-[#FC4C02] focus:bg-white"
              >
                {CONVERTER_DISTANCES.map((d) => (
                  <option key={d.label} value={d.km}>
                    {d.label}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label className="mb-1 block text-[11px] font-bold uppercase tracking-wider text-neutral-500">
                Finish Time (HH:MM:SS)
              </label>
              <input
                type="text"
                value={convTime}
                onChange={(e) => setConvTime(e.target.value)}
                placeholder="HH:MM:SS"
                className="w-full rounded-xl border border-neutral-200 bg-[#F5F6F8] px-3 py-2 font-mono-time text-sm font-semibold text-neutral-900 outline-none focus:border-[#FC4C02] focus:bg-white"
              />
            </div>

            <div className="rounded-xl border border-neutral-200/80 bg-neutral-50 px-3.5 py-2">
              <div className="text-[11px] font-bold uppercase tracking-wider text-neutral-500">
                {convGender === 'M' ? "Women's Equivalent" : "Men's Equivalent"}
              </div>
              <div className="mt-0.5 font-mono-time text-base font-extrabold text-[#FC4C02]">
                {oppositeGenderSeconds !== null ? formatSecondsAsClock(oppositeGenderSeconds) : '—'}
              </div>
            </div>
          </div>

          {parsedSeconds !== null ? (
            <div className="mt-4 grid grid-cols-2 gap-2.5 sm:grid-cols-4">
              {CONVERTER_DISTANCES.map((target) => {
                const predicted = parsedSeconds * Math.pow(target.km / convKm, 1.06);
                const isInput = target.km === convKm;
                return (
                  <div
                    key={target.label}
                    className={`rounded-xl border px-3 py-2.5 ${
                      isInput
                        ? 'border-orange-200 bg-orange-50/60'
                        : 'border-neutral-200 bg-white'
                    }`}
                  >
                    <div className="text-[11px] font-bold uppercase tracking-wider text-neutral-500">
                      {target.label}
                    </div>
                    <div className="mt-1 font-mono-time text-sm font-extrabold text-neutral-900">
                      {formatSecondsAsClock(predicted)}
                    </div>
                    <div className="font-mono-time text-[11px] text-neutral-500">
                      {formatSecondsAsPace(predicted, target.km)}
                    </div>
                  </div>
                );
              })}
            </div>
          ) : (
            <div className="mt-3 text-xs font-medium text-neutral-500">
              Enter a valid time in HH:MM:SS or MM:SS format.
            </div>
          )}
        </section>
      )}

      {/* Filters Card */}
      <div className="overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
        <div className="flex flex-col gap-3 border-b border-neutral-200 px-3.5 py-3 sm:flex-row sm:items-center sm:justify-between sm:px-4">
          <div className="no-scrollbar flex flex-nowrap items-center gap-1.5 overflow-x-auto">
            {CATEGORY_TABS.map((tab) => (
              <button
                key={tab.key}
                type="button"
                onClick={() => handleCategoryChange(tab.key)}
                className={`shrink-0 rounded-full px-3.5 py-1.5 text-xs font-bold transition ${
                  category === tab.key
                    ? 'bg-neutral-900 text-white'
                    : 'bg-neutral-100 text-neutral-600 hover:bg-neutral-200/70 hover:text-neutral-900'
                }`}
              >
                {tab.label}
              </button>
            ))}
          </div>

          <div className="inline-flex w-fit shrink-0 rounded-lg bg-neutral-100 p-0.5">
            <button
              type="button"
              onClick={() => handleGenderChange('M')}
              className={`rounded-md px-3.5 py-1 text-xs font-bold transition ${
                gender === 'M'
                  ? 'bg-white text-neutral-900 shadow-xs'
                  : 'text-neutral-600 hover:text-neutral-900'
              }`}
            >
              Men
            </button>
            <button
              type="button"
              onClick={() => handleGenderChange('F')}
              className={`rounded-md px-3.5 py-1 text-xs font-bold transition ${
                gender === 'F'
                  ? 'bg-white text-neutral-900 shadow-xs'
                  : 'text-neutral-600 hover:text-neutral-900'
              }`}
            >
              Women
            </button>
          </div>
        </div>

        <div className="flex flex-col gap-2.5 bg-neutral-50/60 px-3.5 py-2.5 sm:flex-row sm:items-center sm:justify-between sm:px-4">
          <div className="no-scrollbar flex flex-nowrap items-center gap-1.5 overflow-x-auto">
            <span className="shrink-0 text-[11px] font-semibold uppercase tracking-wider text-neutral-400">
              Year
            </span>
            {YEAR_PILLS.map((yr) => (
              <button
                key={yr}
                type="button"
                onClick={() => handleYearChange(yr)}
                className={`shrink-0 rounded-full px-2.5 py-0.5 font-mono-time text-xs font-semibold transition ${
                  year === yr
                    ? 'bg-[#FC4C02] text-white'
                    : 'bg-white text-neutral-600 ring-1 ring-neutral-200 hover:text-neutral-900'
                }`}
              >
                {yr === 'All' ? 'All-Time' : yr}
              </button>
            ))}
          </div>

          <div className="relative w-full sm:w-64">
            <Search className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-neutral-400" />
            <input
              type="text"
              value={filterQuery}
              onChange={(e) => setFilterQuery(e.target.value)}
              placeholder="Filter athlete, club, race..."
              className="w-full rounded-lg border border-neutral-200 bg-white py-1.5 pl-8 pr-7 text-xs text-neutral-900 placeholder-neutral-400 outline-none transition focus:border-[#FC4C02]"
            />
            {filterQuery && (
              <button
                type="button"
                onClick={() => setFilterQuery('')}
                aria-label="Clear filter"
                className="absolute right-2 top-1/2 -translate-y-1/2 text-neutral-400 hover:text-neutral-700"
              >
                <X className="h-3.5 w-3.5" />
              </button>
            )}
          </div>
        </div>
      </div>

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

      {loading && !data ? (
        <LoadingNotice
          title="Loading rankings..."
          subtitle="Computing fastest verified official finishes."
        />
      ) : entries.length === 0 ? (
        <div className="rounded-2xl border border-neutral-200 bg-white p-10 text-center text-sm text-neutral-500">
          No official finishes found for this distance and filter combination.
        </div>
      ) : (
        <div className="space-y-4">
          {/* Podium Top 3 */}
          {podium.length >= 2 && !normalizedFilter && (
            <div className="grid gap-3 sm:grid-cols-3">
              {podium.map((entry, idx) => {
                const cardAccent =
                  idx === 0
                    ? 'border-amber-300 ring-1 ring-amber-200/70'
                    : idx === 1
                      ? 'border-neutral-300 ring-1 ring-neutral-200/80'
                      : 'border-orange-200 ring-1 ring-orange-200/60';
                const medalBadge =
                  idx === 0 ? (
                    <span className="inline-flex items-center gap-1 rounded-full bg-amber-50 px-2 py-0.5 font-extrabold text-[#B45309] ring-1 ring-amber-200">
                      <Trophy className="h-3.5 w-3.5 text-amber-500" />
                      #{entry.rank}
                    </span>
                  ) : idx === 1 ? (
                    <span className="inline-flex items-center gap-1 rounded-full bg-neutral-100 px-2 py-0.5 font-extrabold text-neutral-700 ring-1 ring-neutral-200">
                      <Medal className="h-3.5 w-3.5 text-neutral-400" />
                      #{entry.rank}
                    </span>
                  ) : (
                    <span className="inline-flex items-center gap-1 rounded-full bg-orange-50 px-2 py-0.5 font-extrabold text-[#FC4C02] ring-1 ring-orange-200">
                      <Medal className="h-3.5 w-3.5 text-[#FC4C02]" />
                      #{entry.rank}
                    </span>
                  );
                return (
                <div
                  key={entry.runnerSlug}
                  className={`rounded-2xl border bg-white p-4 shadow-[0_1px_2px_rgba(0,0,0,0.04)] ${cardAccent}`}
                >
                  <div className="flex items-center justify-between text-xs">
                    {medalBadge}
                    <span className="font-mono-time text-[11px] font-semibold text-neutral-400">
                      {entry.editionYear}
                    </span>
                  </div>

                  <Link
                    to={`/runners/${entry.runnerSlug}`}
                    className="mt-2 block truncate text-sm font-extrabold text-neutral-900 hover:text-[#FC4C02]"
                  >
                    {entry.runnerName}
                  </Link>
                  <div className="truncate text-xs text-neutral-500">
                    {entry.club ?? entry.city ?? '—'}
                  </div>

                  <div className="mt-3 flex items-baseline justify-between border-t border-neutral-100 pt-2.5">
                    <span className="font-mono-time text-lg font-extrabold text-neutral-900">
                      {entry.finishTimeFormatted}
                    </span>
                    {entry.pacePerKm && (
                      <span className="font-mono-time text-xs font-semibold text-neutral-500">
                        {entry.pacePerKm} /km
                      </span>
                    )}
                  </div>

                  <Link
                    to={`/races/${entry.raceSlug}`}
                    className="mt-1 block truncate text-[11px] font-medium text-neutral-400 hover:text-neutral-700"
                  >
                    {entry.raceName}
                  </Link>
                </div>
                );
              })}
            </div>
          )}

          {/* Full Leaderboard Table */}
          <div className="overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-neutral-200 bg-neutral-50/70 text-[11px] font-bold uppercase tracking-wider text-neutral-500">
                  <tr>
                    <th className="w-14 px-4 py-3">Rank</th>
                    <th className="px-4 py-3">Runner</th>
                    <th className="hidden px-4 py-3 md:table-cell">Race</th>
                    <th className="px-4 py-3 text-right">Time</th>
                    <th className="hidden px-4 py-3 text-right sm:table-cell">Pace</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-neutral-100">
                  {filteredEntries.length === 0 ? (
                    <tr>
                      <td colSpan={5} className="px-4 py-8 text-center text-xs text-neutral-500">
                        No athletes or races match &ldquo;{filterQuery.trim()}&rdquo; in this Top {entries.length}.
                      </td>
                    </tr>
                  ) : (
                    filteredEntries.map((entry) => (
                    <tr key={`${entry.rank}-${entry.runnerSlug}`} className="hover:bg-neutral-50/80">
                      <td className="px-4 py-3 font-mono-time text-xs font-extrabold text-neutral-500">
                        {entry.rank}
                      </td>
                      <td className="px-4 py-3">
                        <Link
                          to={`/runners/${entry.runnerSlug}`}
                          className="font-bold text-neutral-900 hover:text-[#FC4C02]"
                        >
                          {entry.runnerName}
                        </Link>
                        {(entry.club || entry.city) && (
                          <div className="text-xs text-neutral-500">
                            {entry.club ?? entry.city}
                          </div>
                        )}
                        <Link
                          to={`/races/${entry.raceSlug}`}
                          className="mt-0.5 block text-[11px] text-neutral-400 hover:text-neutral-700 md:hidden"
                        >
                          {entry.raceName} · {entry.editionYear}
                        </Link>
                      </td>
                      <td className="hidden px-4 py-3 md:table-cell">
                        <Link
                          to={`/races/${entry.raceSlug}`}
                          className="text-xs font-medium text-neutral-600 hover:text-[#FC4C02]"
                        >
                          {entry.raceName}
                        </Link>
                        <div className="font-mono-time text-[11px] text-neutral-400">
                          {entry.editionYear}
                        </div>
                      </td>
                      <td className="px-4 py-3 text-right font-mono-time text-sm font-extrabold text-neutral-900">
                        {entry.finishTimeFormatted}
                      </td>
                      <td className="hidden px-4 py-3 text-right font-mono-time text-xs font-medium text-neutral-500 sm:table-cell">
                        {entry.pacePerKm ? `${entry.pacePerKm} /km` : '—'}
                      </td>
                    </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
            <div className="flex flex-wrap items-center justify-between gap-2 border-t border-neutral-100 bg-neutral-50/60 px-4 py-2.5 text-[11px] font-medium text-neutral-500">
              <span>Showing each athlete&apos;s single fastest official finish in this category.</span>
              <span className="font-mono-time font-semibold text-neutral-600">
                Showing {filteredEntries.length} of {entries.length}
              </span>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
