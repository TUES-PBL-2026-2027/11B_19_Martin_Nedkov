import { ArrowLeft, Award, Eye, EyeOff, MapPin, Shield, Trophy, Users } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../api/client';
import type { RunnerProfile } from '../types/api';

export function RunnerProfilePage() {
  const { slug = '' } = useParams();
  const [profile, setProfile] = useState<RunnerProfile | null>(null);
  const [loading, setLoading] = useState(true);
  const [toggling, setToggling] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    const load = async () => {
      setLoading(true);
      setError(null);
      try {
        const data = await api.getRunnerProfile(slug);
        if (active) setProfile(data);
      } catch (err) {
        if (active) setError(err instanceof Error ? err.message : 'Failed to load profile');
      } finally {
        if (active) setLoading(false);
      }
    };
    void load();
    return () => {
      active = false;
    };
  }, [slug]);

  const handleTogglePrivacy = async () => {
    if (!profile) return;
    setToggling(true);
    try {
      const updated = await api.updateRunnerPrivacy(profile.slug, !profile.hidden);
      setProfile(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update privacy');
    } finally {
      setToggling(false);
    }
  };

  if (loading) {
    return <div className="h-64 animate-pulse rounded-2xl border border-slate-800 bg-[#111927]" />;
  }

  if (error || !profile) {
    return (
      <div className="space-y-4">
        <Link to="/runners" className="inline-flex items-center gap-1.5 text-sm text-emerald-400">
          <ArrowLeft className="h-4 w-4" /> Back to runners
        </Link>
        <div className="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-200">
          {error ?? 'Runner not found'}
        </div>
      </div>
    );
  }

  const finishedRaces = profile.raceHistory.filter((r) => r.status === 'finished');
  const totalKmRaced = finishedRaces.reduce((sum, r) => sum + Number(r.distanceKm), 0);
  const bestRank = finishedRaces.reduce<number | null>(
    (best, r) =>
      r.overallRank !== null && (best === null || r.overallRank < best) ? r.overallRank : best,
    null
  );

  const initials = profile.displayName
    .split(' ')
    .slice(0, 2)
    .map((p) => p[0])
    .join('');

  return (
    <div className="space-y-6">
      <Link
        to="/runners"
        className="inline-flex items-center gap-1.5 text-sm font-medium text-slate-400 hover:text-emerald-400"
      >
        <ArrowLeft className="h-4 w-4" /> All Runners
      </Link>

      {/* Athlete Hero Card */}
      <div className="rounded-2xl border border-slate-800 bg-gradient-to-br from-[#131d2e] to-[#0d1421] p-6 shadow-xl">
        <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex items-center gap-4">
            <div className="flex h-16 w-16 shrink-0 items-center justify-center rounded-2xl bg-emerald-500/15 text-xl font-extrabold text-emerald-300 ring-1 ring-emerald-500/30">
              {profile.hidden ? <Shield className="h-7 w-7" /> : initials}
            </div>
            <div>
              <h1 className="text-2xl font-extrabold text-white sm:text-3xl">
                {profile.displayName}
              </h1>
              <div className="mt-1.5 flex flex-wrap items-center gap-3 text-sm text-slate-400">
                <span className="rounded bg-slate-800 px-2 py-0.5 text-xs font-bold text-slate-200">
                  {profile.gender}
                </span>
                {profile.birthYear && <span>Born {profile.birthYear}</span>}
                {profile.club && (
                  <span className="inline-flex items-center gap-1">
                    <Users className="h-4 w-4 text-slate-500" /> {profile.club}
                  </span>
                )}
                {profile.city && (
                  <span className="inline-flex items-center gap-1">
                    <MapPin className="h-4 w-4 text-slate-500" /> {profile.city}
                  </span>
                )}
              </div>
            </div>
          </div>

          <button
            onClick={handleTogglePrivacy}
            disabled={toggling}
            className={`inline-flex items-center justify-center gap-2 rounded-xl px-4 py-2 text-xs font-bold transition ${
              profile.hidden
                ? 'bg-emerald-500/15 text-emerald-300 ring-1 ring-emerald-500/40 hover:bg-emerald-500/25'
                : 'border border-slate-700 bg-[#080d16] text-slate-300 hover:border-slate-500'
            }`}
          >
            {profile.hidden ? <Eye className="h-4 w-4" /> : <EyeOff className="h-4 w-4" />}
            {profile.hidden ? 'Restore Public Profile (GDPR)' : 'Hide My Profile (GDPR)'}
          </button>
        </div>

        {/* Summary Stat Bar */}
        <div className="mt-5 grid grid-cols-3 gap-3 border-t border-slate-800/90 pt-4">
          <div className="rounded-xl bg-[#0a101b] p-3">
            <div className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">
              Races Finished
            </div>
            <div className="mt-1 font-mono-time text-2xl font-extrabold text-white">
              {finishedRaces.length}
            </div>
          </div>
          <div className="rounded-xl bg-[#0a101b] p-3">
            <div className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">
              Race Distance
            </div>
            <div className="mt-1 font-mono-time text-2xl font-extrabold text-emerald-400">
              {totalKmRaced.toFixed(1)} <span className="text-sm font-semibold text-slate-400">km</span>
            </div>
          </div>
          <div className="rounded-xl bg-[#0a101b] p-3">
            <div className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">
              Best Finish
            </div>
            <div className="mt-1 font-mono-time text-2xl font-extrabold text-amber-300">
              {bestRank ? `#${bestRank}` : '—'}
            </div>
          </div>
        </div>
      </div>

      {/* Personal Bests */}
      <section className="space-y-3">
        <h2 className="flex items-center gap-2 text-lg font-bold text-white">
          <Award className="h-5 w-5 text-amber-400" />
          Personal Bests (PBs)
        </h2>
        {profile.personalBests.length === 0 ? (
          <div className="rounded-2xl border border-slate-800 bg-[#111927] p-6 text-sm text-slate-400">
            {profile.hidden
              ? 'Personal bests are hidden while GDPR privacy mode is active.'
              : 'No finished races recorded yet.'}
          </div>
        ) : (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {profile.personalBests.map((pb) => (
              <div
                key={pb.distanceLabel}
                className="rounded-2xl border border-slate-800 bg-[#111927] p-4 transition hover:border-emerald-500/40"
              >
                <div className="flex items-center justify-between">
                  <span className="text-xs font-extrabold uppercase tracking-wider text-emerald-400">
                    {pb.distanceLabel}
                  </span>
                  <span className="rounded bg-emerald-500/10 px-1.5 py-0.5 font-mono-time text-[11px] font-semibold text-emerald-300">
                    {pb.pbPacePerKm} /km
                  </span>
                </div>
                <div className="mt-2 font-mono-time text-2xl font-extrabold text-white">
                  {pb.pbFormatted}
                </div>
                <div className="mt-2 truncate text-xs text-slate-400" title={pb.raceName}>
                  {pb.raceName}
                </div>
              </div>
            ))}
          </div>
        )}
      </section>

      {/* Race History */}
      <section className="space-y-3">
        <h2 className="flex items-center gap-2 text-lg font-bold text-white">
          <Trophy className="h-5 w-5 text-emerald-400" />
          Race History ({profile.raceHistory.length})
        </h2>
        <div className="overflow-hidden rounded-2xl border border-slate-800 bg-[#111927]">
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-800 bg-[#0b1220] text-xs uppercase tracking-wider text-slate-400">
                <tr>
                  <th className="px-4 py-3">Date</th>
                  <th className="px-4 py-3">Race</th>
                  <th className="px-4 py-3">Distance</th>
                  <th className="px-4 py-3">Rank</th>
                  <th className="px-4 py-3 text-right">Time</th>
                  <th className="px-4 py-3 text-right">Pace</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/70">
                {profile.raceHistory.map((item, idx) => (
                  <tr key={`${item.raceSlug}-${idx}`} className="hover:bg-slate-800/40">
                    <td className="px-4 py-3 text-xs text-slate-400">
                      {new Date(item.startDate).toLocaleDateString('bg-BG')}
                    </td>
                    <td className="px-4 py-3 font-semibold">
                      <Link
                        to={`/races/${item.raceSlug}`}
                        className="text-white hover:text-emerald-400"
                      >
                        {item.raceName}
                      </Link>
                    </td>
                    <td className="px-4 py-3 font-mono-time text-xs text-slate-300">
                      {item.distanceLabel}
                    </td>
                    <td className="px-4 py-3 font-mono-time text-xs">
                      {item.overallRank ? (
                        <span className="font-bold text-emerald-400">#{item.overallRank}</span>
                      ) : (
                        <span className="uppercase text-slate-500">{item.status}</span>
                      )}
                    </td>
                    <td className="px-4 py-3 text-right font-mono-time font-bold text-white">
                      {item.finishTimeFormatted ?? '—'}
                    </td>
                    <td className="px-4 py-3 text-right font-mono-time text-slate-300">
                      {item.pacePerKm ? `${item.pacePerKm} /km` : '—'}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      </section>
    </div>
  );
}
