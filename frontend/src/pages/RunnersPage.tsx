import { ChevronRight, MapPin, Plus, Search, Shield, Users, X } from 'lucide-react';
import { FormEvent, useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api/client';
import type { RunnerSummary } from '../types/api';

export function RunnersPage() {
  const navigate = useNavigate();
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

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <p className="text-xs font-bold uppercase tracking-widest text-emerald-400">
            Unified Athlete Directory
          </p>
          <h1 className="mt-1 text-2xl font-extrabold tracking-tight text-white sm:text-3xl">
            Bulgarian Runner Profiles
          </h1>
          <p className="mt-1 text-sm text-slate-400">
            Search in Cyrillic or Latin (e.g. &ldquo;Иван&rdquo; or &ldquo;ivan&rdquo;) — matched automatically across races.
          </p>
        </div>

        <button
          onClick={() => setShowCreate(true)}
          className="inline-flex items-center justify-center gap-2 rounded-xl bg-emerald-500 px-4 py-2.5 text-sm font-bold text-slate-950 shadow-lg shadow-emerald-500/20 transition hover:bg-emerald-400"
        >
          <Plus className="h-4 w-4" />
          Create Profile
        </button>
      </div>

      <div className="relative">
        <Search className="pointer-events-none absolute left-4 top-1/2 h-5 w-5 -translate-y-1/2 text-slate-500" />
        <input
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Search runner name, club (Begach, 5kmrun), or city..."
          className="w-full rounded-2xl border border-slate-700/80 bg-[#111927] py-3.5 pl-12 pr-4 text-sm text-white placeholder-slate-500 outline-none focus:border-emerald-500/60"
        />
      </div>

      {error && (
        <div className="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-200">
          {error}
        </div>
      )}

      {loading ? (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {[1, 2, 3, 4, 5, 6].map((i) => (
            <div key={i} className="h-24 animate-pulse rounded-2xl border border-slate-800 bg-[#111927]" />
          ))}
        </div>
      ) : runners.length === 0 ? (
        <div className="rounded-2xl border border-slate-800 bg-[#111927] p-10 text-center text-slate-400">
          No runners found matching &ldquo;{query}&rdquo;.
        </div>
      ) : (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {runners.map((runner) => (
            <Link
              key={runner.id}
              to={`/runners/${runner.slug}`}
              className="group flex items-center justify-between rounded-2xl border border-slate-800 bg-[#111927] p-4 transition hover:border-emerald-500/40 hover:bg-[#162133]"
            >
              <div className="flex items-center gap-3.5">
                <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-emerald-500/15 font-bold text-emerald-300 ring-1 ring-emerald-500/30">
                  {runner.hidden ? (
                    <Shield className="h-5 w-5" />
                  ) : (
                    runner.displayName
                      .split(' ')
                      .slice(0, 2)
                      .map((p) => p[0])
                      .join('')
                  )}
                </div>
                <div className="min-w-0">
                  <div className="truncate font-bold text-white group-hover:text-emerald-300">
                    {runner.displayName}
                  </div>
                  <div className="mt-0.5 flex flex-wrap items-center gap-2 text-xs text-slate-400">
                    <span>{runner.gender}</span>
                    {runner.club && (
                      <span className="inline-flex items-center gap-1">
                        <Users className="h-3 w-3 text-slate-500" />
                        {runner.club}
                      </span>
                    )}
                    {runner.city && (
                      <span className="inline-flex items-center gap-1">
                        <MapPin className="h-3 w-3 text-slate-500" />
                        {runner.city}
                      </span>
                    )}
                  </div>
                </div>
              </div>
              <ChevronRight className="h-5 w-5 shrink-0 text-slate-500 transition group-hover:translate-x-0.5 group-hover:text-emerald-400" />
            </Link>
          ))}
        </div>
      )}

      {showCreate && (
        <CreateRunnerModal
          onClose={() => setShowCreate(false)}
          onCreated={(slug) => {
            setShowCreate(false);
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
  onCreated: (slug: string) => void;
}) {
  const [fullName, setFullName] = useState('');
  const [gender, setGender] = useState('M');
  const [birthYear, setBirthYear] = useState('2009');
  const [city, setCity] = useState('Sofia');
  const [club, setClub] = useState('5kmrun Sofia');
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
      onCreated(created.slug);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to create profile');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm">
      <div className="w-full max-w-md rounded-2xl border border-slate-700 bg-[#111927] p-6 shadow-2xl">
        <div className="flex items-center justify-between">
          <h2 className="text-lg font-bold text-white">Create Athlete Profile</h2>
          <button onClick={onClose} className="rounded-lg p-1 text-slate-400 hover:bg-slate-800">
            <X className="h-5 w-5" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="mt-4 space-y-3.5">
          {error && (
            <p className="rounded-lg bg-rose-500/15 px-3 py-2 text-xs text-rose-200">{error}</p>
          )}
          <div>
            <label className="text-xs font-semibold text-slate-300">Full Name (Cyrillic or Latin)</label>
            <input
              required
              value={fullName}
              onChange={(e) => setFullName(e.target.value)}
              placeholder="e.g. Мартин Недков"
              className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
            />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-semibold text-slate-300">Gender</label>
              <select
                value={gender}
                onChange={(e) => setGender(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              >
                <option value="M">Male</option>
                <option value="F">Female</option>
                <option value="Other">Other</option>
              </select>
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-300">Birth Year</label>
              <input
                type="number"
                min={1920}
                max={2025}
                value={birthYear}
                onChange={(e) => setBirthYear(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-semibold text-slate-300">City</label>
              <input
                value={city}
                onChange={(e) => setCity(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-300">Running Club</label>
              <input
                value={club}
                onChange={(e) => setClub(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>
          </div>

          <div>
            <label className="text-xs font-semibold text-slate-300">Bio / Goal (optional)</label>
            <textarea
              rows={2}
              value={bio}
              onChange={(e) => setBio(e.target.value)}
              placeholder="Chasing sub-19 5K & Vitosha 100 finisher..."
              className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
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
              disabled={busy}
              className="rounded-xl bg-emerald-500 px-4 py-2 text-sm font-bold text-slate-950 hover:bg-emerald-400 disabled:opacity-60"
            >
              {busy ? 'Creating...' : 'Create Profile'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
