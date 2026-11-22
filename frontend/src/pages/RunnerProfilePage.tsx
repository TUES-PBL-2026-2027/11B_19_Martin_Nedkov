import {
  ArrowLeft,
  Award,
  CheckCircle2,
  ExternalLink,
  Eye,
  EyeOff,
  MapPin,
  Pencil,
  Plus,
  RefreshCw,
  Shield,
  ShieldCheck,
  Trash2,
  Trophy,
  Users,
  X,
} from 'lucide-react';
import { FormEvent, useEffect, useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { api } from '../api/client';
import type { RunnerPb, RunnerProfile, StravaStatus } from '../types/api';

const PRESET_DISTANCES = [
  { label: '5 km', km: 5 },
  { label: '10 km', km: 10 },
  { label: '21.1 km', km: 21.1 },
  { label: '42.2 km', km: 42.2 },
  { label: '100 km', km: 100 },
];

export function RunnerProfilePage() {
  const { slug = '' } = useParams();
  const [searchParams] = useSearchParams();
  const [profile, setProfile] = useState<RunnerProfile | null>(null);
  const [stravaStatus, setStravaStatus] = useState<StravaStatus | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(
    searchParams.get('strava') === 'connected'
      ? 'Strava connected! Your GPS-recorded PRs have been synced and verified.'
      : null
  );

  const [showAddPr, setShowAddPr] = useState(false);
  const [showEditProfile, setShowEditProfile] = useState(false);
  const [showStravaGuide, setShowStravaGuide] = useState(false);

  const loadAll = async () => {
    setLoading(true);
    setError(null);
    try {
      const [data, sStatus] = await Promise.all([
        api.getRunnerProfile(slug),
        api.getStravaStatus().catch(() => ({ configured: false, authorizeUrlTemplate: null })),
      ]);
      setProfile(data);
      setStravaStatus(sStatus);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load profile');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void loadAll();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [slug]);

  const handleTogglePrivacy = async () => {
    if (!profile) return;
    setBusy(true);
    try {
      setProfile(await api.updateRunnerPrivacy(profile.slug, !profile.hidden));
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update privacy');
    } finally {
      setBusy(false);
    }
  };

  const handleDeletePr = async (recordId: string) => {
    if (!profile) return;
    setBusy(true);
    setError(null);
    try {
      setProfile(await api.deletePersonalRecord(profile.slug, recordId));
      setNotice('Personal record removed.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to delete PR');
    } finally {
      setBusy(false);
    }
  };

  const handleConnectStrava = async () => {
    if (!profile) return;
    if (!stravaStatus?.configured) {
      setShowStravaGuide((prev) => !prev);
      return;
    }
    setBusy(true);
    try {
      const { authorizeUrl } = await api.getStravaConnectUrl(profile.slug);
      window.location.href = authorizeUrl;
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not initiate Strava OAuth');
      setBusy(false);
    }
  };

  const handleSyncStrava = async () => {
    if (!profile) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const res = await api.syncStrava(profile.slug);
      setProfile(await api.getRunnerProfile(profile.slug));
      setNotice(res.message);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Strava sync failed');
    } finally {
      setBusy(false);
    }
  };

  if (loading) {
    return <div className="h-64 animate-pulse rounded-2xl border border-slate-800 bg-[#111927]" />;
  }

  if (error && !profile) {
    return (
      <div className="space-y-4">
        <Link to="/runners" className="inline-flex items-center gap-1.5 text-sm text-emerald-400">
          <ArrowLeft className="h-4 w-4" /> Back to runners
        </Link>
        <div className="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-200">
          {error}
        </div>
      </div>
    );
  }

  if (!profile) return null;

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

      {notice && (
        <div className="flex items-center gap-2 rounded-xl border border-emerald-500/30 bg-emerald-500/15 px-4 py-3 text-sm text-emerald-200">
          <CheckCircle2 className="h-5 w-5 shrink-0 text-emerald-400" />
          {notice}
        </div>
      )}

      {error && (
        <div className="rounded-xl border border-rose-500/30 bg-rose-500/10 px-4 py-3 text-sm text-rose-200">
          {error}
        </div>
      )}

      {/* Athlete Hero Card */}
      <div className="rounded-2xl border border-slate-800 bg-gradient-to-br from-[#131d2e] to-[#0d1421] p-6 shadow-xl">
        <div className="flex flex-col gap-4 lg:flex-row lg:items-start lg:justify-between">
          <div className="flex items-start gap-4">
            <div className="flex h-16 w-16 shrink-0 items-center justify-center rounded-2xl bg-emerald-500/15 text-xl font-extrabold text-emerald-300 ring-1 ring-emerald-500/30">
              {profile.hidden ? <Shield className="h-7 w-7" /> : initials}
            </div>
            <div>
              <div className="flex flex-wrap items-center gap-2">
                <h1 className="text-2xl font-extrabold text-white sm:text-3xl">
                  {profile.displayName}
                </h1>
                {profile.stravaConnected && (
                  <span className="inline-flex items-center gap-1 rounded-full bg-orange-500/15 px-2.5 py-0.5 text-xs font-bold text-orange-300 ring-1 ring-orange-500/30">
                    <ShieldCheck className="h-3.5 w-3.5" /> Strava Linked
                  </span>
                )}
              </div>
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
              {profile.bio && <p className="mt-2.5 max-w-2xl text-sm text-slate-300">{profile.bio}</p>}
            </div>
          </div>

          <div className="flex flex-wrap gap-2">
            <button
              onClick={() => setShowEditProfile(true)}
              className="inline-flex items-center gap-1.5 rounded-xl border border-slate-700 bg-[#080d16] px-3.5 py-2 text-xs font-bold text-slate-200 hover:border-emerald-500"
            >
              <Pencil className="h-3.5 w-3.5" /> Edit Profile
            </button>
            <button
              onClick={handleTogglePrivacy}
              disabled={busy}
              className={`inline-flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-bold transition ${
                profile.hidden
                  ? 'bg-emerald-500/15 text-emerald-300 ring-1 ring-emerald-500/40'
                  : 'border border-slate-700 bg-[#080d16] text-slate-300 hover:border-slate-500'
              }`}
            >
              {profile.hidden ? <Eye className="h-3.5 w-3.5" /> : <EyeOff className="h-3.5 w-3.5" />}
              {profile.hidden ? 'Restore GDPR' : 'Hide Profile'}
            </button>
          </div>
        </div>

        {/* Summary Stat Bar */}
        <div className="mt-5 grid grid-cols-3 gap-3 border-t border-slate-800/90 pt-4">
          <div className="rounded-xl bg-[#0a101b] p-3">
            <div className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">
              Official Races
            </div>
            <div className="mt-1 font-mono-time text-2xl font-extrabold text-white">
              {finishedRaces.length}
            </div>
          </div>
          <div className="rounded-xl bg-[#0a101b] p-3">
            <div className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">
              Official Race km
            </div>
            <div className="mt-1 font-mono-time text-2xl font-extrabold text-emerald-400">
              {totalKmRaced.toFixed(1)}{' '}
              <span className="text-sm font-semibold text-slate-400">km</span>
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

      {/* Strava Anti-Cheat Verification Banner */}
      <div className="rounded-2xl border border-orange-500/30 bg-gradient-to-r from-orange-500/10 via-[#111927] to-[#111927] p-4">
        <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <div className="flex items-center gap-2 text-sm font-extrabold text-orange-300">
              <ShieldCheck className="h-4 w-4" />
              Anti-Cheat PR Verification via Strava
            </div>
            <p className="mt-1 text-xs text-slate-300">
              Connect Strava to import GPS-recorded runs automatically (manual Strava entries are
              rejected so PR badges cannot be faked).
            </p>
          </div>
          {profile.stravaConnected ? (
            <button
              onClick={handleSyncStrava}
              disabled={busy}
              className="inline-flex shrink-0 items-center justify-center gap-2 rounded-xl bg-orange-500 px-4 py-2 text-xs font-extrabold text-slate-950 transition hover:bg-orange-400 disabled:opacity-60"
            >
              <RefreshCw className="h-3.5 w-3.5" />
              Sync Verified PRs from Strava
            </button>
          ) : (
            <button
              onClick={handleConnectStrava}
              disabled={busy}
              className="inline-flex shrink-0 items-center justify-center gap-2 rounded-xl bg-orange-500 px-4 py-2 text-xs font-extrabold text-slate-950 transition hover:bg-orange-400 disabled:opacity-60"
            >
              Connect Strava Account
            </button>
          )}
        </div>

        {showStravaGuide && !stravaStatus?.configured && (
          <div className="mt-3 rounded-xl border border-orange-500/20 bg-[#080d16] p-3.5 text-xs text-slate-300">
            <p className="font-bold text-orange-300">
              2-Minute Setup to Activate Live Strava OAuth on Your Machine:
            </p>
            <ol className="mt-1.5 list-decimal space-y-1 pl-4 text-slate-400">
              <li>
                Create a free app at{' '}
                <a
                  href="https://www.strava.com/settings/api"
                  target="_blank"
                  rel="noreferrer"
                  className="text-orange-300 underline"
                >
                  strava.com/settings/api
                </a>{' '}
                with Authorization Callback Domain: <code className="text-slate-200">localhost</code>
              </li>
              <li>
                Set <code className="text-emerald-300">STRAVA_CLIENT_ID</code> and{' '}
                <code className="text-emerald-300">STRAVA_CLIENT_SECRET</code> in your backend terminal, then restart Spring Boot.
              </li>
              <li>Click <strong>Connect Strava Account</strong> again — OAuth2 + GPS PR verification is already wired!</li>
            </ol>
          </div>
        )}
      </div>

      {/* Personal Bests */}
      <section className="space-y-3">
        <div className="flex items-center justify-between">
          <h2 className="flex items-center gap-2 text-lg font-bold text-white">
            <Award className="h-5 w-5 text-amber-400" />
            Personal Bests (PRs)
          </h2>
          {!profile.hidden && (
            <button
              onClick={() => setShowAddPr(true)}
              className="inline-flex items-center gap-1.5 rounded-xl bg-emerald-500 px-3.5 py-2 text-xs font-bold text-slate-950 transition hover:bg-emerald-400"
            >
              <Plus className="h-4 w-4" /> Add PR
            </button>
          )}
        </div>

        {profile.personalBests.length === 0 ? (
          <div className="rounded-2xl border border-slate-800 bg-[#111927] p-6 text-sm text-slate-400">
            {profile.hidden
              ? 'Personal bests are hidden while GDPR privacy mode is active.'
              : 'No PRs yet. Finish an official race, connect Strava, or add a self-reported PR above.'}
          </div>
        ) : (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {profile.personalBests.map((pb, idx) => (
              <PbCard
                key={pb.id ?? `${pb.distanceLabel}-${pb.verificationSource}-${idx}`}
                pb={pb}
                onDelete={pb.id ? () => void handleDeletePr(pb.id!) : undefined}
              />
            ))}
          </div>
        )}
      </section>

      {/* Race History */}
      <section className="space-y-3">
        <h2 className="flex items-center gap-2 text-lg font-bold text-white">
          <Trophy className="h-5 w-5 text-emerald-400" />
          Official Race History ({profile.raceHistory.length})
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
                {profile.raceHistory.length === 0 ? (
                  <tr>
                    <td colSpan={6} className="px-4 py-8 text-center text-slate-400">
                      No official races linked yet.
                    </td>
                  </tr>
                ) : (
                  profile.raceHistory.map((item, idx) => (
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
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      </section>

      {showAddPr && (
        <AddPrModal
          slug={profile.slug}
          onClose={() => setShowAddPr(false)}
          onSaved={(updated) => {
            setProfile(updated);
            setShowAddPr(false);
            setNotice('Personal record added (labeled Self-Reported).');
          }}
        />
      )}

      {showEditProfile && (
        <EditProfileModal
          profile={profile}
          onClose={() => setShowEditProfile(false)}
          onSaved={(updated) => {
            setProfile(updated);
            setShowEditProfile(false);
            setNotice('Profile updated.');
          }}
        />
      )}
    </div>
  );
}

function PbCard({ pb, onDelete }: { pb: RunnerPb; onDelete?: () => void }) {
  const badge =
    pb.verificationSource === 'official_race'
      ? {
          text: 'Official Race',
          cls: 'bg-emerald-500/15 text-emerald-300 ring-emerald-500/30',
        }
      : pb.verificationSource === 'strava'
        ? {
            text: 'Strava Verified',
            cls: 'bg-orange-500/15 text-orange-300 ring-orange-500/30',
          }
        : {
            text: 'Self-Reported',
            cls: 'bg-slate-700/70 text-slate-300 ring-slate-600',
          };

  return (
    <div className="flex flex-col justify-between rounded-2xl border border-slate-800 bg-[#111927] p-4 transition hover:border-emerald-500/40">
      <div>
        <div className="flex items-center justify-between gap-2">
          <span className="text-xs font-extrabold uppercase tracking-wider text-white">
            {pb.distanceLabel}
          </span>
          <span className={`inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[10px] font-bold ring-1 ${badge.cls}`}>
            {pb.verificationSource !== 'self_reported' && <ShieldCheck className="h-3 w-3" />}
            {badge.text}
          </span>
        </div>

        <div className="mt-2 font-mono-time text-2xl font-extrabold text-white">
          {pb.pbFormatted}
        </div>
        <div className="mt-0.5 font-mono-time text-xs font-semibold text-emerald-300">
          {pb.pbPacePerKm} /km
        </div>
      </div>

      <div className="mt-3 flex items-center justify-between gap-2 border-t border-slate-800/80 pt-2.5 text-xs text-slate-400">
        <span className="truncate" title={pb.raceName ?? ''}>
          {pb.raceName ?? new Date(pb.achievedOn).toLocaleDateString('bg-BG')}
        </span>
        <div className="flex shrink-0 items-center gap-1.5">
          {pb.proofUrl && (
            <a
              href={pb.proofUrl}
              target="_blank"
              rel="noreferrer"
              title="Open verification link"
              className="text-orange-300 hover:text-orange-200"
            >
              <ExternalLink className="h-3.5 w-3.5" />
            </a>
          )}
          {onDelete && (
            <button
              onClick={onDelete}
              title="Delete PR"
              className="text-slate-500 hover:text-rose-400"
            >
              <Trash2 className="h-3.5 w-3.5" />
            </button>
          )}
        </div>
      </div>
    </div>
  );
}

function AddPrModal({
  slug,
  onClose,
  onSaved,
}: {
  slug: string;
  onClose: () => void;
  onSaved: (profile: RunnerProfile) => void;
}) {
  const [preset, setPreset] = useState('5 km');
  const [distanceKm, setDistanceKm] = useState('5');
  const [time, setTime] = useState('19:30');
  const [achievedDate, setAchievedDate] = useState(new Date().toISOString().slice(0, 10));
  const [eventName, setEventName] = useState('');
  const [proofUrl, setProofUrl] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handlePresetChange = (label: string) => {
    setPreset(label);
    const found = PRESET_DISTANCES.find((d) => d.label === label);
    if (found) setDistanceKm(String(found.km));
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const updated = await api.addPersonalRecord(slug, {
        distanceLabel: preset,
        distanceKm: Number(distanceKm),
        time,
        achievedDate,
        eventName: eventName || undefined,
        proofUrl: proofUrl || undefined,
      });
      onSaved(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save PR');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm">
      <div className="w-full max-w-md rounded-2xl border border-slate-700 bg-[#111927] p-6 shadow-2xl">
        <div className="flex items-center justify-between">
          <h2 className="text-lg font-bold text-white">Add Personal Record (PR)</h2>
          <button onClick={onClose} className="rounded-lg p-1 text-slate-400 hover:bg-slate-800">
            <X className="h-5 w-5" />
          </button>
        </div>
        <p className="mt-1 text-xs text-slate-400">
          Manually added PRs are clearly marked <strong>Self-Reported</strong>. For a verified badge,
          run an official synced race or link Strava.
        </p>

        <form onSubmit={handleSubmit} className="mt-4 space-y-3.5">
          {error && (
            <p className="rounded-lg bg-rose-500/15 px-3 py-2 text-xs text-rose-200">{error}</p>
          )}

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-semibold text-slate-300">Distance</label>
              <select
                value={preset}
                onChange={(e) => handlePresetChange(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              >
                {PRESET_DISTANCES.map((d) => (
                  <option key={d.label} value={d.label}>
                    {d.label}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-300">Time (MM:SS or HH:MM:SS)</label>
              <input
                required
                value={time}
                onChange={(e) => setTime(e.target.value)}
                placeholder="19:30 or 01:28:10"
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 font-mono-time text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-semibold text-slate-300">Date Achieved</label>
              <input
                type="date"
                required
                value={achievedDate}
                onChange={(e) => setAchievedDate(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-300">Event / Course</label>
              <input
                value={eventName}
                onChange={(e) => setEventName(e.target.value)}
                placeholder="e.g. Южен парк / Track"
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>
          </div>

          <div>
            <label className="text-xs font-semibold text-slate-300">Proof Link (optional)</label>
            <input
              type="url"
              value={proofUrl}
              onChange={(e) => setProofUrl(e.target.value)}
              placeholder="https://www.strava.com/activities/..."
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
              {busy ? 'Saving...' : 'Save PR'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}

function EditProfileModal({
  profile,
  onClose,
  onSaved,
}: {
  profile: RunnerProfile;
  onClose: () => void;
  onSaved: (updated: RunnerProfile) => void;
}) {
  const [city, setCity] = useState(profile.city ?? '');
  const [club, setClub] = useState(profile.club ?? '');
  const [birthYear, setBirthYear] = useState(profile.birthYear ? String(profile.birthYear) : '');
  const [bio, setBio] = useState(profile.bio ?? '');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const updated = await api.updateRunnerProfile(profile.slug, {
        birthYear: birthYear ? Number(birthYear) : null,
        city: city || undefined,
        club: club || undefined,
        bio: bio || undefined,
      });
      onSaved(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update profile');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm">
      <div className="w-full max-w-md rounded-2xl border border-slate-700 bg-[#111927] p-6 shadow-2xl">
        <div className="flex items-center justify-between">
          <h2 className="text-lg font-bold text-white">Edit Athlete Profile</h2>
          <button onClick={onClose} className="rounded-lg p-1 text-slate-400 hover:bg-slate-800">
            <X className="h-5 w-5" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="mt-4 space-y-3.5">
          {error && (
            <p className="rounded-lg bg-rose-500/15 px-3 py-2 text-xs text-rose-200">{error}</p>
          )}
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
          <div>
            <label className="text-xs font-semibold text-slate-300">Running Club</label>
            <input
              value={club}
              onChange={(e) => setClub(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
            />
          </div>
          <div>
            <label className="text-xs font-semibold text-slate-300">Bio / Goal</label>
            <textarea
              rows={3}
              value={bio}
              onChange={(e) => setBio(e.target.value)}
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
              {busy ? 'Saving...' : 'Save Changes'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
