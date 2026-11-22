import { ChevronRight, MapPin, Search, Shield, Users } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api/client';
import type { RunnerSummary } from '../types/api';

export function RunnersPage() {
  const [query, setQuery] = useState('');
  const [runners, setRunners] = useState<RunnerSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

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

      <div className="relative">
        <Search className="pointer-events-none absolute left-4 top-1/2 h-5 w-5 -translate-y-1/2 text-slate-500" />
        <input
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Search runner name, club (Begach, 5kmrun), or city..."
          className="w-full rounded-2xl border border-slate-700/80 bg-[#131c2b] py-3.5 pl-12 pr-4 text-sm text-white placeholder-slate-500 outline-none focus:border-emerald-500/60"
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
            <div key={i} className="h-24 animate-pulse rounded-2xl border border-slate-800 bg-[#131c2b]" />
          ))}
        </div>
      ) : runners.length === 0 ? (
        <div className="rounded-2xl border border-slate-800 bg-[#131c2b] p-10 text-center text-slate-400">
          No runners found matching &ldquo;{query}&rdquo;.
        </div>
      ) : (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {runners.map((runner) => (
            <Link
              key={runner.id}
              to={`/runners/${runner.slug}`}
              className="group flex items-center justify-between rounded-2xl border border-slate-800 bg-[#131c2b] p-4 transition hover:border-emerald-500/40 hover:bg-[#162133]"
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
                <div>
                  <div className="font-bold text-white group-hover:text-emerald-300">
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
              <ChevronRight className="h-5 w-5 text-slate-500 transition group-hover:translate-x-0.5 group-hover:text-emerald-400" />
            </Link>
          ))}
        </div>
      )}
    </div>
  );
}
