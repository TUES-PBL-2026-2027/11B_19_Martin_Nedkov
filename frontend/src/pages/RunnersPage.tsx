import {
  ChevronLeft,
  ChevronRight,
  Loader2,
  MapPin,
  Plus,
  Search,
  Shield,
  ShieldCheck,
  UserCheck,
  Users,
  X,
} from 'lucide-react';
import { FormEvent, useEffect, useState } from 'react';
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { api } from '../api/client';
import { LoadingNotice } from '../components/LoadingNotice';
import { useAuth } from '../context/AuthContext';
import type { RunnerDirectoryPage } from '../types/api';
import { readCache, writeCache } from '../utils/apiCache';
import { usePageMeta } from '../utils/seo';

const PAGE_SIZE = 24;

function getDirectoryCacheInfo(
  query: string,
  gender: string,
  city: string,
  claimedOnly: boolean,
  page: number
) {
  const trimmed = query.trim();
  const isDefault = !trimmed && !gender && city === 'All' && !claimedOnly && page === 1;
  const cacheKey = isDefault
    ? 'runners:dir:default'
    : `runners:dir:${trimmed.toLowerCase()}|${gender}|${city}|${claimedOnly}|${page}`;
  return { isDefault, cacheKey };
}

export function RunnersPage() {
  usePageMeta({
    title: 'Runners Directory — RunHub Bulgaria',
    description:
      'Search thousands of Bulgarian runners, running clubs, best recorded times, and 3-year race histories across Bulgaria.',
    canonicalPath: '/runners',
  });
  const location = useLocation();
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const { user, openAuthModal, refreshMe } = useAuth();

  const rawGender = searchParams.get('gender');
  const gender = rawGender === 'M' || rawGender === 'F' ? rawGender : '';
  const city = searchParams.get('city') || 'All';
  const claimedOnly = searchParams.get('verified') === '1';
  const rawPage = Number(searchParams.get('page'));
  const page = Number.isInteger(rawPage) && rawPage > 0 ? rawPage : 1;

  const [query, setQuery] = useState(() => searchParams.get('q') ?? '');

  useEffect(() => {
    const urlQ = searchParams.get('q') ?? '';
    setQuery((prev) => (prev === urlQ ? prev : urlQ));
  }, [searchParams]);

  const initialCache = getDirectoryCacheInfo(query, gender, city, claimedOnly, page);
  const initialCachedDir = readCache<RunnerDirectoryPage>(
    initialCache.cacheKey,
    1000 * 60 * 60 * 12,
    initialCache.isDefault
  );
  const [directory, setDirectory] = useState<RunnerDirectoryPage | null>(initialCachedDir);
  const [loading, setLoading] = useState(!initialCachedDir);
  const [refreshing, setRefreshing] = useState(Boolean(initialCachedDir));
  const [error, setError] = useState<string | null>(null);
  const [showCreate, setShowCreate] = useState(false);

  const updateSearchParams = (updates: {
    q?: string;
    gender?: string;
    city?: string;
    verified?: boolean;
    page?: number;
  }) => {
    const next = new URLSearchParams(searchParams);
    if (updates.q !== undefined) {
      if (updates.q.length > 0) next.set('q', updates.q);
      else next.delete('q');
    }
    if (updates.gender !== undefined) {
      if (updates.gender) next.set('gender', updates.gender);
      else next.delete('gender');
    }
    if (updates.city !== undefined) {
      if (updates.city && updates.city !== 'All') next.set('city', updates.city);
      else next.delete('city');
    }
    if (updates.verified !== undefined) {
      if (updates.verified) next.set('verified', '1');
      else next.delete('verified');
    }
    if (updates.page !== undefined) {
      if (updates.page > 1) next.set('page', String(updates.page));
      else next.delete('page');
    }
    setSearchParams(next, { replace: true });
  };

  useEffect(() => {
    let active = true;
    const { isDefault, cacheKey } = getDirectoryCacheInfo(query, gender, city, claimedOnly, page);
    const cached = readCache<RunnerDirectoryPage>(cacheKey, 1000 * 60 * 60 * 12, isDefault);
    if (cached) {
      setDirectory(cached);
      setLoading(false);
      setRefreshing(true);
    }

    const timer = setTimeout(async () => {
      if (!cached) {
        setLoading(true);
        setRefreshing(false);
      }
      setError(null);
      try {
        const data = await api.getRunnerDirectory({
          q: query.trim() || undefined,
          gender: gender || undefined,
          city: city !== 'All' ? city : undefined,
          claimedOnly,
          page,
          pageSize: PAGE_SIZE,
        });
        if (active) {
          setDirectory(data);
          writeCache(cacheKey, data, isDefault);
        }
      } catch (err) {
        if (active && !cached) {
          setError(err instanceof Error ? err.message : 'Failed to load runners');
        }
      } finally {
        if (active) {
          setLoading(false);
          setRefreshing(false);
        }
      }
    }, cached ? 50 : 180);

    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [query, gender, city, claimedOnly, page]);

  const handlePrimaryCta = () => {
    if (!user) {
      openAuthModal('register');
      return;
    }
    if (user.claimedRunnerSlug) {
      navigate(`/runners/${user.claimedRunnerSlug}`);
      return;
    }
    setShowCreate(true);
  };

  const runners = directory?.items ?? [];
  const totalItems = directory?.totalItems ?? 0;
  const totalPages = directory?.totalPages ?? 1;
  const cityPills = ['All', ...(directory?.topCities ?? [])];

  return (
    <div className="space-y-5">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div className="flex items-center gap-2.5">
          <h1 className="text-xl font-extrabold tracking-tight text-neutral-900 sm:text-[28px]">
            Runners
          </h1>
          {!loading && totalItems > 0 && (
            <span className="font-mono-time text-xs font-semibold text-neutral-400">
              {totalItems.toLocaleString()}
            </span>
          )}
          {refreshing && (
            <span className="inline-flex items-center gap-1.5 rounded-full bg-white px-2.5 py-0.5 text-[11px] font-semibold text-neutral-500 ring-1 ring-neutral-200">
              <Loader2 className="h-3 w-3 animate-spin text-[#FC4C02]" />
              Updating...
            </span>
          )}
        </div>

        <button
          type="button"
          onClick={handlePrimaryCta}
          className="inline-flex items-center justify-center gap-1.5 rounded-xl bg-[#FC4C02] px-4 py-2.5 text-xs font-bold text-white shadow-[0_1px_2px_rgba(0,0,0,0.08)] transition hover:bg-[#E04300] active:bg-[#CC3B00]"
        >
          {user?.claimedRunnerSlug ? (
            <>
              <UserCheck className="h-4 w-4" />
              My runner profile
            </>
          ) : (
            <>
              <Plus className="h-4 w-4" />
              Appear as a runner
            </>
          )}
        </button>
      </div>

      {/* Search & Filters Card */}
      <div className="overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
        <div className="relative border-b border-neutral-100">
          <Search className="pointer-events-none absolute left-4 top-1/2 h-4 w-4 -translate-y-1/2 text-neutral-400" />
          <input
            value={query}
            onChange={(e) => {
              const next = e.target.value;
              setQuery(next);
              updateSearchParams({ q: next, page: 1 });
            }}
            placeholder="Search runners, clubs, or cities..."
            className="w-full bg-white py-3.5 pl-11 pr-10 text-sm text-neutral-900 placeholder-neutral-400 outline-none"
          />
          {query && (
            <button
              type="button"
              aria-label="Clear search"
              onClick={() => {
                setQuery('');
                updateSearchParams({ q: '', page: 1 });
              }}
              className="absolute right-3 top-1/2 -translate-y-1/2 rounded-lg p-1 text-neutral-400 hover:bg-neutral-100 hover:text-neutral-700"
            >
              <X className="h-4 w-4" />
            </button>
          )}
        </div>

        <div className="flex flex-col gap-2 bg-neutral-50/70 px-3.5 py-2.5 sm:flex-row sm:items-center sm:justify-between sm:px-4">
          {/* City Pills */}
          <div className="no-scrollbar flex flex-nowrap items-center gap-1.5 overflow-x-auto pb-0.5 sm:pb-0">
            {cityPills.map((c) => (
              <button
                key={c}
                type="button"
                onClick={() => updateSearchParams({ city: c, page: 1 })}
                className={`shrink-0 rounded-full px-3 py-1 text-xs font-semibold transition ${
                  city === c
                    ? 'bg-neutral-900 text-white'
                    : 'bg-white text-neutral-600 ring-1 ring-neutral-200 hover:text-neutral-900'
                }`}
              >
                {c}
              </button>
            ))}
          </div>

          {/* Gender + Verified Filter */}
          <div className="flex flex-wrap items-center gap-2 sm:shrink-0">
            <div className="inline-flex rounded-lg bg-neutral-200/60 p-0.5">
              {[
                { key: '', label: 'All' },
                { key: 'M', label: 'Men' },
                { key: 'F', label: 'Women' },
              ].map((g) => (
                <button
                  key={g.key}
                  type="button"
                  onClick={() => updateSearchParams({ gender: g.key, page: 1 })}
                  className={`rounded-md px-2.5 py-1 text-xs font-semibold transition ${
                    gender === g.key
                      ? 'bg-white text-neutral-900 shadow-xs'
                      : 'text-neutral-600 hover:text-neutral-900'
                  }`}
                >
                  {g.label}
                </button>
              ))}
            </div>

            <button
              type="button"
              onClick={() => updateSearchParams({ verified: !claimedOnly, page: 1 })}
              className={`inline-flex items-center gap-1 rounded-lg px-2.5 py-1.5 text-xs font-semibold transition ${
                claimedOnly
                  ? 'bg-emerald-600 text-white'
                  : 'bg-white text-neutral-600 ring-1 ring-neutral-200 hover:text-neutral-900'
              }`}
            >
              <ShieldCheck className="h-3.5 w-3.5" />
              Verified
            </button>
          </div>
        </div>
      </div>

      {error && (
        <div className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">
          {error}
        </div>
      )}

      {loading ? (
        <div className="space-y-3">
          <LoadingNotice
            title="Loading runners..."
            subtitle="Fetching the Bulgarian runner directory."
          />
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {[1, 2, 3, 4, 5, 6].map((i) => (
              <div
                key={i}
                className="flex animate-pulse items-center gap-3.5 rounded-2xl border border-neutral-200 bg-white p-4"
              >
                <div className="h-11 w-11 shrink-0 rounded-xl bg-neutral-100" />
                <div className="min-w-0 flex-1 space-y-2">
                  <div className="h-3.5 w-32 rounded bg-neutral-200" />
                  <div className="h-2.5 w-24 rounded bg-neutral-100" />
                </div>
              </div>
            ))}
          </div>
        </div>
      ) : runners.length === 0 ? (
        <div className="rounded-2xl border border-neutral-200 bg-white p-10 text-center text-sm text-neutral-500">
          No runners match your current filters.
        </div>
      ) : (
        <>
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {runners.map((runner) => (
              <Link
                key={runner.id}
                to={`/runners/${runner.slug}`}
                state={{ fromRunnersSearch: location.search }}
                className="group flex items-center justify-between gap-2 rounded-2xl border border-neutral-200 bg-white p-3.5 shadow-[0_1px_2px_rgba(0,0,0,0.04)] transition hover:border-neutral-300 hover:bg-neutral-50 active:bg-neutral-100 sm:p-4"
              >
                <div className="flex min-w-0 items-center gap-3.5">
                  <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-neutral-100 text-sm font-extrabold text-neutral-700">
                    {runner.hidden ? (
                      <Shield className="h-5 w-5 text-neutral-400" />
                    ) : (
                      runner.displayName
                        .split(' ')
                        .slice(0, 2)
                        .map((p) => p[0])
                        .join('')
                    )}
                  </div>
                  <div className="min-w-0">
                    <div className="flex items-center gap-1.5">
                      <span className="truncate text-sm font-bold text-neutral-900 transition group-hover:text-[#FC4C02]">
                        {runner.displayName}
                      </span>
                      {runner.claimed && (
                        <ShieldCheck
                          className="h-3.5 w-3.5 shrink-0 text-[#15803D]"
                          aria-label="Verified profile"
                        />
                      )}
                    </div>
                    <div className="mt-0.5 flex flex-wrap items-center gap-x-2 gap-y-0.5 text-xs text-neutral-500">
                      <span>{runner.gender}</span>
                      {runner.racesCount > 0 && (
                        <span className="font-mono-time font-semibold text-neutral-600">
                          {runner.racesCount} {runner.racesCount === 1 ? 'race' : 'races'}
                        </span>
                      )}
                      {runner.club && (
                        <span className="inline-flex items-center gap-1 truncate">
                          <Users className="h-3 w-3 shrink-0 text-neutral-400" />
                          <span className="truncate">{runner.club}</span>
                        </span>
                      )}
                      {runner.city && (
                        <span className="inline-flex items-center gap-1">
                          <MapPin className="h-3 w-3 shrink-0 text-neutral-400" />
                          {runner.city}
                        </span>
                      )}
                    </div>
                  </div>
                </div>
                <ChevronRight className="h-4 w-4 shrink-0 text-neutral-300 transition group-hover:translate-x-0.5 group-hover:text-neutral-600" />
              </Link>
            ))}
          </div>

          {totalPages > 1 && (
            <div className="flex items-center justify-between rounded-2xl border border-neutral-200 bg-white px-4 py-3 text-xs text-neutral-600 shadow-[0_1px_2px_rgba(0,0,0,0.03)]">
              <span>
                Showing {(page - 1) * PAGE_SIZE + 1}–{Math.min(page * PAGE_SIZE, totalItems)} of{' '}
                {totalItems.toLocaleString()} runners
              </span>
              <div className="flex items-center gap-1.5">
                <button
                  type="button"
                  disabled={page <= 1}
                  onClick={() => updateSearchParams({ page: Math.max(1, page - 1) })}
                  className="inline-flex items-center gap-1 rounded-lg border border-neutral-200 bg-white px-2.5 py-1.5 font-semibold text-neutral-700 hover:bg-neutral-50 disabled:opacity-40"
                >
                  <ChevronLeft className="h-3.5 w-3.5" /> Prev
                </button>
                <span className="px-2 font-mono-time font-semibold">
                  {page} / {totalPages}
                </span>
                <button
                  type="button"
                  disabled={page >= totalPages}
                  onClick={() => updateSearchParams({ page: Math.min(totalPages, page + 1) })}
                  className="inline-flex items-center gap-1 rounded-lg border border-neutral-200 bg-white px-2.5 py-1.5 font-semibold text-neutral-700 hover:bg-neutral-50 disabled:opacity-40"
                >
                  Next <ChevronRight className="h-3.5 w-3.5" />
                </button>
              </div>
            </div>
          )}
        </>
      )}

      {showCreate && (
        <CreateRunnerModal
          onClose={() => setShowCreate(false)}
          onCreated={async (slug) => {
            setShowCreate(false);
            await refreshMe();
            navigate(`/runners/${slug}`);
          }}
        />
      )}
    </div>
  );
}

function CreateRunnerModal({
  onClose,
  onCreated,
}: {
  onClose: () => void;
  onCreated: (slug: string) => Promise<void>;
}) {
  const [fullName, setFullName] = useState('');
  const [gender, setGender] = useState('M');
  const [birthYear, setBirthYear] = useState('');
  const [city, setCity] = useState('');
  const [club, setClub] = useState('');
  const [bio, setBio] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const created = await api.createRunner({
        fullName,
        gender,
        birthYear: birthYear ? Number(birthYear) : undefined,
        city: city || undefined,
        club: club || undefined,
        bio: bio || undefined,
      });
      await onCreated(created.slug);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to create profile');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-neutral-950/40 p-4 backdrop-blur-[2px]">
      <div className="w-full max-w-md rounded-2xl border border-neutral-200 bg-white p-6 shadow-xl">
        <div className="flex items-center justify-between">
          <h2 className="text-lg font-extrabold text-neutral-900">Create Athlete Profile</h2>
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
            <label className="text-xs font-semibold text-neutral-700">Real name</label>
            <input
              required
              value={fullName}
              onChange={(e) => setFullName(e.target.value)}
              placeholder="Name as on official race results"
              className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
            />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-semibold text-neutral-700">Gender</label>
              <select
                value={gender}
                onChange={(e) => setGender(e.target.value)}
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              >
                <option value="M">Male</option>
                <option value="F">Female</option>
                <option value="Other">Other</option>
              </select>
            </div>
            <div>
              <label className="text-xs font-semibold text-neutral-700">Birth year</label>
              <input
                type="number"
                min={1920}
                max={2025}
                value={birthYear}
                onChange={(e) => setBirthYear(e.target.value)}
                placeholder="YYYY"
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-semibold text-neutral-700">City</label>
              <input
                value={city}
                onChange={(e) => setCity(e.target.value)}
                placeholder="City"
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-neutral-700">Running club</label>
              <input
                value={club}
                onChange={(e) => setClub(e.target.value)}
                placeholder="Club name"
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
          </div>

          <div>
            <label className="text-xs font-semibold text-neutral-700">Bio / Goal (optional)</label>
            <textarea
              rows={2}
              value={bio}
              onChange={(e) => setBio(e.target.value)}
              placeholder="Short bio or running goal"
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
              disabled={busy}
              className="rounded-xl bg-[#FC4C02] px-4 py-2 text-sm font-bold text-white hover:bg-[#E04300] disabled:opacity-60"
            >
              {busy ? 'Creating...' : 'Create profile'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
