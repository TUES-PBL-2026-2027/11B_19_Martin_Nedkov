import { ChevronRight, MapPin, Plus, Search, Shield, UserCheck, Users, X } from 'lucide-react';
import { FormEvent, useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api/client';
import { useAuth } from '../context/AuthContext';
import type { RunnerSummary } from '../types/api';

export function RunnersPage() {
  const navigate = useNavigate();
  const { user, openAuthModal, refreshMe } = useAuth();
  const [query, setQuery] = useState('');
  const [runners, setRunners] = useState<RunnerSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [showCreate, setShowCreate] = useState(false);

  useEffect(() => {
    const timer = setTimeout(async () => {
      setLoading(true);
      setError(null);
      try {
        const data = await api.searchRunners(query.trim() || undefined);
        setRunners(data);
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Failed to load runners');
      } finally {
        setLoading(false);
      }
    }, 180);

    return () => clearTimeout(timer);
  }, [query]);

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

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-xl font-extrabold tracking-tight text-neutral-900 sm:text-[28px]">
            Athlete Directory
          </h1>
          <p className="mt-0.5 text-xs text-neutral-500 sm:mt-1 sm:text-sm">
            Search in Cyrillic or Latin (e.g. &ldquo;Иван&rdquo; or &ldquo;ivan&rdquo;) — race results match automatically.
          </p>
        </div>

        <button
          type="button"
          onClick={handlePrimaryCta}
          className="inline-flex items-center justify-center gap-1.5 rounded-xl bg-[#FC4C02] px-4 py-2.5 text-xs font-bold text-white shadow-[0_1px_2px_rgba(0,0,0,0.08)] transition hover:bg-[#E04300] active:bg-[#CC3B00]"
        >
          {user?.claimedRunnerSlug ? (
            <>
              <UserCheck className="h-4 w-4" />
              Open my profile
            </>
          ) : (
            <>
              <Plus className="h-4 w-4" />
              Create my profile
            </>
          )}
        </button>
      </div>

      <div className="relative">
        <Search className="pointer-events-none absolute left-4 top-1/2 h-4 w-4 -translate-y-1/2 text-neutral-400" />
        <input
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Search runner name, club (Begach, 5kmrun), or city..."
          className="w-full rounded-2xl border border-neutral-200 bg-white py-3.5 pl-11 pr-4 text-sm text-neutral-900 placeholder-neutral-400 shadow-[0_1px_2px_rgba(0,0,0,0.04)] outline-none transition focus:border-[#FC4C02]"
        />
      </div>

      {error && (
        <div className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">
          {error}
        </div>
      )}

      {loading ? (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {[1, 2, 3, 4, 5, 6].map((i) => (
            <div
              key={i}
              className="h-20 animate-pulse rounded-2xl border border-neutral-200 bg-white"
            />
          ))}
        </div>
      ) : runners.length === 0 ? (
        <div className="rounded-2xl border border-neutral-200 bg-white p-10 text-center text-sm text-neutral-500">
          No runners found matching &ldquo;{query}&rdquo;.
        </div>
      ) : (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {runners.map((runner) => (
            <Link
              key={runner.id}
              to={`/runners/${runner.slug}`}
              className="group flex items-center justify-between rounded-2xl border border-neutral-200 bg-white p-3.5 shadow-[0_1px_2px_rgba(0,0,0,0.04)] transition hover:border-neutral-300 hover:bg-neutral-50 active:bg-neutral-100 sm:p-4"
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
                  <div className="truncate text-sm font-bold text-neutral-900 transition group-hover:text-[#FC4C02]">
                    {runner.displayName}
                  </div>
                  <div className="mt-0.5 flex flex-wrap items-center gap-2 text-xs text-neutral-500">
                    <span>{runner.gender}</span>
                    {runner.club && (
                      <span className="inline-flex items-center gap-1">
                        <Users className="h-3 w-3 text-neutral-400" />
                        {runner.club}
                      </span>
                    )}
                    {runner.city && (
                      <span className="inline-flex items-center gap-1">
                        <MapPin className="h-3 w-3 text-neutral-400" />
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
      )}

      {showCreate && (
        <CreateRunnerModal
          defaultName={user?.displayName ?? ''}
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
  defaultName,
  onClose,
  onCreated,
}: {
  defaultName: string;
  onClose: () => void;
  onCreated: (slug: string) => Promise<void>;
}) {
  const [fullName, setFullName] = useState(defaultName);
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
            <label className="text-xs font-semibold text-neutral-700">Full name</label>
            <input
              required
              value={fullName}
              onChange={(e) => setFullName(e.target.value)}
              placeholder="e.g. Ivan Petrov"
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
                placeholder="e.g. 1996"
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
                placeholder="e.g. Sofia"
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-neutral-700">Running club</label>
              <input
                value={club}
                onChange={(e) => setClub(e.target.value)}
                placeholder="e.g. Begach"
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
              placeholder="Chasing sub-19 5K & Vitosha 100 finisher..."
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
