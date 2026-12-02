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
  Share2,
  Shield,
  ShieldCheck,
  Trash2,
  Trophy,
  Unlink,
  Upload,
  UserCheck,
  Users,
  X,
} from 'lucide-react';
import { ChangeEvent, FormEvent, useEffect, useMemo, useState } from 'react';
import { Link, useLocation, useParams, useSearchParams } from 'react-router-dom';
import { api } from '../api/client';
import { LoadingNotice } from '../components/LoadingNotice';
import { StoryShareModal } from '../components/StoryShareModal';
import { useAuth } from '../context/AuthContext';
import type { RunnerPb, RunnerProfile, StravaStatus } from '../types/api';
import { readCache, writeCache } from '../utils/apiCache';
import { usePageMeta } from '../utils/seo';
import type { StoryCardPayload } from '../utils/storyCardRenderer';

const PRESET_DISTANCES = [
  { label: '5 km', km: 5 },
  { label: '10 km', km: 10 },
  { label: '21.1 km', km: 21.1 },
  { label: '42.2 km', km: 42.2 },
  { label: '100 km', km: 100 },
];

export function RunnerProfilePage() {
  const { slug = '' } = useParams();
  const location = useLocation();
  const [searchParams] = useSearchParams();
  const fromRunnersSearch =
    (location.state as { fromRunnersSearch?: string } | null)?.fromRunnersSearch ?? '';
  const backToRunnersUrl = fromRunnersSearch ? `/runners${fromRunnersSearch}` : '/runners';
  const { user, openAuthModal, refreshMe } = useAuth();

  const [profile, setProfile] = useState<RunnerProfile | null>(null);
  const [stravaStatus, setStravaStatus] = useState<StravaStatus | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const stravaParam = searchParams.get('strava');
  const [error, setError] = useState<string | null>(
    stravaParam === 'claim_mismatch'
      ? 'Strava verification did not match any official race date & distance on this profile. Try verifying with your bib number or 5kmrun ID instead.'
      : stravaParam === 'already_claimed'
        ? 'This profile is already claimed or your account is already linked to another runner.'
        : stravaParam === 'error'
          ? 'Strava connection failed. Please try again.'
          : null
  );
  const [notice, setNotice] = useState<string | null>(
    stravaParam === 'connected'
      ? 'Strava connected! Your GPS-recorded PRs have been synced and verified.'
      : stravaParam === 'claimed'
        ? 'Profile verified and claimed via Strava! Your GPS-recorded PRs have been synced.'
        : stravaParam === 'cancelled'
          ? 'Strava authorization was cancelled.'
          : null
  );

  const [showAddPr, setShowAddPr] = useState(false);
  const [showEditProfile, setShowEditProfile] = useState(false);
  const [showClaimModal, setShowClaimModal] = useState(false);
  const [showRemovalModal, setShowRemovalModal] = useState(false);
  const [showStravaGuide, setShowStravaGuide] = useState(false);
  const [sharePayload, setSharePayload] = useState<StoryCardPayload | null>(null);

  const runnerJsonLd = useMemo(() => {
    if (!profile || profile.hidden || !profile.claimed) return null;
    return {
      '@context': 'https://schema.org',
      '@type': 'Person',
      name: profile.displayName,
      affiliation: profile.club ? { '@type': 'SportsTeam', name: profile.club } : undefined,
      homeLocation: profile.city ? { '@type': 'Place', name: profile.city } : undefined,
    };
  }, [profile]);

  usePageMeta({
    title:
      profile && !profile.hidden
        ? `${profile.displayName} — Race Results & Best Times | RunHub`
        : 'Runner Profile | RunHub Bulgaria',
    description:
      profile && !profile.hidden
        ? `Official Bulgarian race results, best recorded times, and 3-year race history for ${profile.displayName}${profile.club ? ` (${profile.club})` : ''} on RunHub.`
        : 'Official Bulgarian athlete running profile and race history on RunHub.',
    canonicalPath: `/runners/${slug}`,
    jsonLd: runnerJsonLd,
    noIndex: !profile || profile.hidden || !profile.claimed,
  });

  const loadAll = async (preserveError = false) => {
    const cacheKey = `runner:${slug}:${user?.id ?? 'anon'}`;
    const cached = readCache<RunnerProfile>(cacheKey, 1000 * 60 * 15);
    if (cached) {
      setProfile(cached);
      setLoading(false);
    } else {
      setLoading(true);
    }
    if (!preserveError) {
      setError(null);
    }
    try {
      const [data, sStatus] = await Promise.all([
        api.getRunnerProfile(slug),
        api.getStravaStatus().catch(() => ({ configured: false, authorizeUrlTemplate: null })),
      ]);
      setProfile(data);
      writeCache(cacheKey, data);
      setStravaStatus(sStatus);
    } catch (err) {
      if (!cached) {
        setError(err instanceof Error ? err.message : 'Failed to load profile');
      }
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void loadAll(Boolean(stravaParam));
    if (stravaParam === 'claimed') {
      void refreshMe();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [slug, user?.id]);

  const handleOpenClaim = () => {
    if (!profile) return;
    if (!user) {
      openAuthModal('login');
      return;
    }
    setShowClaimModal(true);
  };

  const handleTogglePrivacy = async () => {
    if (!profile) return;
    setBusy(true);
    setError(null);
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

  const handleUnlinkResult = async (resultId: string, raceName: string) => {
    if (!profile) return;
    const confirmed = window.confirm(
      `Remove "${raceName}" from your profile? The result will remain on the race leaderboard under a separate unclaimed entry.`
    );
    if (!confirmed) return;

    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      setProfile(await api.unlinkRaceResult(profile.slug, resultId));
      setNotice(`Removed "${raceName}" from your profile.`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not unlink race result');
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
    return (
      <div className="space-y-4">
        <LoadingNotice
          title="Loading runner profile..."
          subtitle="Fetching recorded times and 3-year race history."
        />
        <div className="animate-pulse space-y-4 rounded-2xl border border-neutral-200 bg-white p-6">
          <div className="flex items-center gap-4">
            <div className="h-14 w-14 rounded-2xl bg-neutral-100" />
            <div className="space-y-2">
              <div className="h-6 w-48 rounded bg-neutral-200" />
              <div className="h-3.5 w-32 rounded bg-neutral-100" />
            </div>
          </div>
          <div className="grid grid-cols-3 gap-3 pt-2">
            <div className="h-16 rounded-xl bg-neutral-100" />
            <div className="h-16 rounded-xl bg-neutral-100" />
            <div className="h-16 rounded-xl bg-neutral-100" />
          </div>
        </div>
      </div>
    );
  }

  if (error && !profile) {
    return (
      <div className="space-y-4">
        <Link to={backToRunnersUrl} className="inline-flex items-center gap-1.5 text-sm font-semibold text-[#FC4C02]">
          <ArrowLeft className="h-4 w-4" /> Back to runners
        </Link>
        <div className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">
          {error}
        </div>
      </div>
    );
  }

  if (!profile) return null;

  const isOwner = profile.ownedByCurrentUser;
  const finishedRaces = profile.raceHistory.filter(
    (r) =>
      r.status === 'finished' ||
      (r.rankingMode === 'distance' && r.distanceAchievedKm != null && r.distanceAchievedKm > 0)
  );
  const totalKmRaced = finishedRaces.reduce(
    (sum, r) =>
      sum +
      Number(
        r.rankingMode === 'distance' && r.distanceAchievedKm != null
          ? r.distanceAchievedKm
          : r.distanceKm
      ),
    0
  );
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
    <div className="space-y-5">
      <Link
        to={backToRunnersUrl}
        className="inline-flex items-center gap-1.5 text-xs font-semibold text-neutral-500 hover:text-neutral-900"
      >
        <ArrowLeft className="h-3.5 w-3.5" /> {fromRunnersSearch ? 'Back to results' : 'All Runners'}
      </Link>

      {notice && (
        <div className="flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-xs font-medium text-emerald-800">
          <CheckCircle2 className="h-4 w-4 shrink-0 text-[#15803D]" />
          {notice}
        </div>
      )}

      {error && (
        <div className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-xs font-medium text-red-700">
          {error}
        </div>
      )}

      {/* Claim Banner when unclaimed */}
      {!profile.claimed && (
        <div className="flex flex-col gap-3 rounded-2xl border border-orange-200 bg-orange-50/70 p-4 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <p className="text-sm font-bold text-neutral-900">
              {profile.hasPendingClaimByCurrentUser
                ? 'Verification request pending review'
                : 'Is this your runner profile?'}
            </p>
            <p className="mt-0.5 text-xs text-neutral-600">
              {profile.hasPendingClaimByCurrentUser
                ? 'Your manual verification request has been submitted. You can also verify instantly with a watch .GPX file or race bib.'
                : 'Verify instantly with a watch .GPX file or race bib, or request manual review to claim your results and manage your PRs.'}
            </p>
          </div>
          <button
            type="button"
            onClick={handleOpenClaim}
            disabled={busy}
            className="inline-flex shrink-0 items-center justify-center gap-1.5 rounded-xl bg-[#FC4C02] px-4 py-2 text-xs font-bold text-white transition hover:bg-[#E04300] disabled:opacity-60"
          >
            <UserCheck className="h-4 w-4" />
            {user ? 'Verify & claim profile' : 'Sign in to claim'}
          </button>
        </div>
      )}

      {/* Athlete Hero Card */}
      <div className="rounded-2xl border border-neutral-200 bg-white p-4 shadow-[0_1px_2px_rgba(0,0,0,0.04)] sm:p-6">
        <div className="flex flex-col gap-4 lg:flex-row lg:items-start lg:justify-between">
          <div className="flex items-start gap-3.5 sm:gap-4">
            <div className="flex h-14 w-14 shrink-0 items-center justify-center rounded-2xl bg-neutral-100 text-lg font-extrabold text-neutral-800 sm:h-16 sm:w-16 sm:text-xl">
              {profile.hidden ? <Shield className="h-7 w-7 text-neutral-400" /> : initials}
            </div>
            <div className="min-w-0">
              <div className="flex flex-wrap items-center gap-2">
                <h1 className="text-xl font-extrabold tracking-tight text-neutral-900 sm:text-3xl">
                  {profile.displayName}
                </h1>
                {profile.claimed && (
                  <span className="inline-flex items-center gap-1 rounded-full bg-emerald-50 px-2.5 py-0.5 text-[11px] font-bold text-[#15803D] ring-1 ring-emerald-200">
                    <ShieldCheck className="h-3.5 w-3.5" /> Verified Athlete
                  </span>
                )}
                {profile.stravaConnected && (
                  <span className="inline-flex items-center gap-1 rounded-full bg-orange-50 px-2.5 py-0.5 text-[11px] font-bold text-[#FC4C02] ring-1 ring-orange-200">
                    Strava Linked
                  </span>
                )}
              </div>

              <div className="mt-1.5 flex flex-wrap items-center gap-3 text-sm text-neutral-500">
                <span className="rounded bg-neutral-100 px-2 py-0.5 text-xs font-bold text-neutral-700">
                  {profile.gender}
                </span>
                {isOwner && profile.birthYear && (
                  <span className="text-xs text-neutral-500">Born {profile.birthYear} (private)</span>
                )}
                {profile.club && (
                  <span className="inline-flex items-center gap-1">
                    <Users className="h-4 w-4 text-neutral-400" /> {profile.club}
                  </span>
                )}
                {profile.city && (
                  <span className="inline-flex items-center gap-1">
                    <MapPin className="h-4 w-4 text-neutral-400" /> {profile.city}
                  </span>
                )}
              </div>

              {profile.bio && (
                <p className="mt-2.5 max-w-2xl text-sm leading-relaxed text-neutral-700">
                  {profile.bio}
                </p>
              )}
            </div>
          </div>

          <div className="flex flex-wrap gap-2">
            {!profile.hidden && (
              <button
                type="button"
                onClick={() =>
                  setSharePayload({
                    kind: 'athlete_summary',
                    runnerName: profile.displayName,
                    club: profile.club,
                    city: profile.city,
                    verified: profile.claimed,
                    stravaConnected: profile.stravaConnected,
                    totalRaces: finishedRaces.length,
                    totalKm: totalKmRaced,
                    bestRank,
                    personalBests: profile.personalBests.slice(0, 4).map((pb) => ({
                      distanceLabel: pb.distanceLabel,
                      timeFormatted: pb.pbFormatted,
                      pacePerKm: pb.pbPacePerKm,
                      verificationSource: pb.verificationSource,
                    })),
                    shareUrl: `${window.location.origin}/runners/${profile.slug}`,
                  })
                }
                className="inline-flex items-center gap-1.5 rounded-xl border border-neutral-200 bg-white px-3.5 py-2 text-xs font-bold text-neutral-700 hover:bg-neutral-50"
              >
                <Share2 className="h-3.5 w-3.5 text-[#FC4C02]" /> Share card
              </button>
            )}
            {isOwner && (
              <>
                <button
                  type="button"
                  onClick={() => setShowEditProfile(true)}
                  className="inline-flex items-center gap-1.5 rounded-xl border border-neutral-200 bg-white px-3.5 py-2 text-xs font-bold text-neutral-700 hover:bg-neutral-50"
                >
                  <Pencil className="h-3.5 w-3.5" /> Edit profile
                </button>
                <button
                  type="button"
                  onClick={() => void handleTogglePrivacy()}
                  disabled={busy}
                  className="inline-flex items-center gap-1.5 rounded-xl border border-neutral-200 bg-white px-3.5 py-2 text-xs font-bold text-neutral-700 hover:bg-neutral-50"
                >
                  {profile.hidden ? <Eye className="h-3.5 w-3.5" /> : <EyeOff className="h-3.5 w-3.5" />}
                  {profile.hidden ? 'Restore public profile' : 'Hide profile (GDPR)'}
                </button>
              </>
            )}
            {!isOwner && !profile.hidden && (
              <button
                type="button"
                onClick={() => setShowRemovalModal(true)}
                className="inline-flex items-center gap-1.5 rounded-xl border border-neutral-200 bg-white px-3.5 py-2 text-xs font-bold text-neutral-600 hover:bg-neutral-50 hover:text-neutral-900"
              >
                <Shield className="h-3.5 w-3.5 text-neutral-500" /> Request removal (GDPR)
              </button>
            )}
          </div>
        </div>

        {/* Summary Metrics */}
        <div className="mt-4 grid grid-cols-3 gap-2 border-t border-neutral-100 pt-4 sm:mt-5 sm:gap-3">
          <div className="rounded-xl bg-[#F5F6F8] p-2.5 sm:p-3.5">
            <div className="text-[10px] font-bold uppercase tracking-wider text-neutral-500 sm:text-[11px]">
              Races
            </div>
            <div className="mt-1 font-mono-time text-lg font-extrabold text-neutral-900 sm:text-2xl">
              {finishedRaces.length}
            </div>
          </div>
          <div className="rounded-xl bg-[#F5F6F8] p-2.5 sm:p-3.5">
            <div className="text-[10px] font-bold uppercase tracking-wider text-neutral-500 sm:text-[11px]">
              Distance
            </div>
            <div className="mt-1 font-mono-time text-lg font-extrabold text-neutral-900 sm:text-2xl">
              {totalKmRaced.toFixed(1)}{' '}
              <span className="text-xs font-semibold text-neutral-500 sm:text-sm">km</span>
            </div>
          </div>
          <div className="rounded-xl bg-[#F5F6F8] p-2.5 sm:p-3.5">
            <div className="text-[10px] font-bold uppercase tracking-wider text-neutral-500 sm:text-[11px]">
              Best Finish
            </div>
            <div className="mt-1 font-mono-time text-lg font-extrabold text-[#B45309] sm:text-2xl">
              {bestRank ? `#${bestRank}` : '—'}
            </div>
          </div>
        </div>
      </div>

      {/* Owner-only Strava Verification Card (only shown when configured on server or for admins) */}
      {isOwner && (stravaStatus?.configured || user?.role === 'admin') && (
        <div className="rounded-2xl border border-neutral-200 bg-white p-5 shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
          <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <div className="flex items-center gap-2 text-sm font-extrabold text-neutral-900">
                <ShieldCheck className="h-4 w-4 text-[#FC4C02]" />
                Strava GPS Verification
              </div>
              <p className="mt-1 text-xs text-neutral-500">
                Sync GPS-recorded runs directly from Strava to earn verified PR badges (manual activities are excluded).
              </p>
            </div>
            {profile.stravaConnected ? (
              <button
                type="button"
                onClick={() => void handleSyncStrava()}
                disabled={busy}
                className="inline-flex shrink-0 items-center justify-center gap-2 rounded-xl bg-[#FC4C02] px-4 py-2 text-xs font-bold text-white transition hover:bg-[#E04300] disabled:opacity-60"
              >
                <RefreshCw className="h-3.5 w-3.5" />
                Sync Strava PRs
              </button>
            ) : (
              <button
                type="button"
                onClick={() => void handleConnectStrava()}
                disabled={busy}
                className="inline-flex shrink-0 items-center justify-center gap-2 rounded-xl bg-[#FC4C02] px-4 py-2 text-xs font-bold text-white transition hover:bg-[#E04300] disabled:opacity-60"
              >
                Connect Strava
              </button>
            )}
          </div>

          {showStravaGuide && !stravaStatus?.configured && (
            <div className="mt-3 rounded-xl border border-neutral-200 bg-neutral-50 p-3.5 text-xs text-neutral-600">
              {user?.role === 'admin' ? (
                <>
                  <p className="font-bold text-neutral-900">Enable Strava OAuth (Admin Setup):</p>
                  <ol className="mt-1.5 list-decimal space-y-1 pl-4">
                    <li>
                      Create an app at{' '}
                      <a
                        href="https://www.strava.com/settings/api"
                        target="_blank"
                        rel="noreferrer"
                        className="font-semibold text-[#FC4C02] underline"
                      >
                        strava.com/settings/api
                      </a>{' '}
                      with Authorization Callback Domain <code>runscore-bg-api.onrender.com</code>.
                    </li>
                    <li>
                      Set <code>STRAVA_CLIENT_ID</code> and <code>STRAVA_CLIENT_SECRET</code> in your
                      Render backend environment variables.
                    </li>
                  </ol>
                </>
              ) : (
                <p>Strava OAuth connection is being enabled on RunHub — check back soon.</p>
              )}
            </div>
          )}
        </div>
      )}

      {/* Best Recorded Times */}
      <section className="space-y-3">
        <div className="flex items-center justify-between">
          <h2 className="flex items-center gap-2 text-base font-extrabold text-neutral-900">
            <Award className="h-5 w-5 text-[#FC4C02]" />
            Best Recorded Times
          </h2>
          {isOwner && !profile.hidden && (
            <button
              type="button"
              onClick={() => setShowAddPr(true)}
              className="inline-flex items-center gap-1.5 rounded-xl bg-neutral-900 px-3.5 py-2 text-xs font-bold text-white transition hover:bg-neutral-800"
            >
              <Plus className="h-3.5 w-3.5" /> Add time
            </button>
          )}
        </div>

        {profile.personalBests.length === 0 ? (
          <div className="rounded-2xl border border-neutral-200 bg-white p-6 text-sm text-neutral-500">
            {profile.hidden
              ? 'Recorded times are hidden while privacy mode is enabled.'
              : 'No recorded race times yet.'}
          </div>
        ) : (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {profile.personalBests.map((pb, idx) => (
              <PbCard
                key={pb.id ?? `${pb.distanceLabel}-${pb.verificationSource}-${idx}`}
                pb={pb}
                onDelete={isOwner && pb.id ? () => void handleDeletePr(pb.id!) : undefined}
              />
            ))}
          </div>
        )}
      </section>

      {/* Race History */}
      <section className="space-y-3">
        <h2 className="flex items-center gap-2 text-base font-extrabold text-neutral-900">
          <Trophy className="h-5 w-5 text-[#FC4C02]" />
          Race History ({profile.raceHistory.length})
        </h2>
        <div className="overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
          {/* Mobile History Cards */}
          <div className="divide-y divide-neutral-100 sm:hidden">
            {profile.raceHistory.length === 0 ? (
              <div className="px-4 py-8 text-center text-sm text-neutral-500">
                No official races linked yet.
              </div>
            ) : (
              profile.raceHistory.map((item, idx) => (
                <div
                  key={`${item.raceSlug}-${idx}-m`}
                  className="flex items-center justify-between gap-2.5 px-3.5 py-3"
                >
                  <div className="min-w-0">
                    <Link
                      to={`/races/${item.raceSlug}`}
                      className="line-clamp-2 text-sm font-bold leading-snug text-neutral-900 active:text-[#FC4C02]"
                    >
                      {item.raceName}
                    </Link>
                    <div className="mt-1 flex flex-wrap items-center gap-1.5 text-[11px] text-neutral-500">
                      <span>
                        {new Date(item.startDate).toLocaleDateString('en-GB', {
                          day: '2-digit',
                          month: 'short',
                          year: 'numeric',
                        })}
                      </span>
                      <span>·</span>
                      <span className="rounded bg-neutral-100 px-1.5 py-0.5 font-mono-time font-semibold text-neutral-700">
                        {item.distanceLabel}
                      </span>
                      {item.overallRank && (
                        <span className="font-mono-time font-bold text-neutral-900">
                          #{item.overallRank}
                        </span>
                      )}
                    </div>
                  </div>

                  <div className="flex shrink-0 items-center gap-1.5">
                    <div className="text-right">
                      {item.rankingMode === 'distance' && item.distanceAchievedKm != null ? (
                        <>
                          <div className="font-mono-time text-sm font-extrabold text-neutral-900">
                            {Number(item.distanceAchievedKm).toFixed(2)} km
                          </div>
                          <div className="font-mono-time text-[11px] text-neutral-500">
                            {item.lapsCompleted != null ? `${item.lapsCompleted} laps · ` : ''}
                            {item.finishTimeFormatted ?? '—'}
                          </div>
                        </>
                      ) : (
                        <>
                          <div className="font-mono-time text-sm font-extrabold text-neutral-900">
                            {item.finishTimeFormatted ?? '—'}
                          </div>
                          <div className="font-mono-time text-[11px] text-neutral-500">
                            {item.pacePerKm ? `${item.pacePerKm} /km` : item.status.toUpperCase()}
                          </div>
                        </>
                      )}
                    </div>
                    {isOwner && item.resultId && (
                      <button
                        type="button"
                        aria-label="Not my result"
                        title="Not my result"
                        disabled={busy}
                        onClick={() => void handleUnlinkResult(item.resultId!, item.raceName)}
                        className="flex h-9 w-9 items-center justify-center rounded-xl text-neutral-400 active:bg-neutral-100 active:text-red-600 disabled:opacity-40"
                      >
                        <Unlink className="h-4 w-4" />
                      </button>
                    )}
                    {item.finishTimeFormatted && (
                      <button
                        type="button"
                        aria-label="Share story card for this race"
                        onClick={() =>
                          setSharePayload({
                            kind: 'race_finish',
                            raceName: item.raceName,
                            city: profile.city,
                            dateIso: item.startDate,
                            distanceLabel: item.distanceLabel,
                            runnerName: profile.displayName,
                            club: profile.club,
                            finishTimeFormatted: item.finishTimeFormatted!,
                            pacePerKm: item.pacePerKm,
                            overallRank: item.overallRank,
                            genderRank: item.genderRank,
                            gender: profile.gender,
                            category: item.category,
                            shareUrl: `${window.location.origin}/races/${item.raceSlug}`,
                          })
                        }
                        className="flex h-9 w-9 items-center justify-center rounded-xl text-neutral-400 active:bg-neutral-100 active:text-[#FC4C02]"
                      >
                        <Share2 className="h-4 w-4" />
                      </button>
                    )}
                  </div>
                </div>
              ))
            )}
          </div>

          <div className="hidden overflow-x-auto sm:block">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-neutral-200 bg-neutral-50 text-[11px] font-bold uppercase tracking-wider text-neutral-500">
                <tr>
                  <th className="px-4 py-3">Date</th>
                  <th className="px-4 py-3">Race</th>
                  <th className="px-4 py-3">Distance</th>
                  <th className="px-4 py-3">Rank</th>
                  <th className="px-4 py-3 text-right">Time</th>
                  <th className="px-4 py-3 text-right">Pace</th>
                  <th className="w-10 px-3 py-3" />
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {profile.raceHistory.length === 0 ? (
                  <tr>
                    <td colSpan={7} className="px-4 py-8 text-center text-sm text-neutral-500">
                      No official races linked yet.
                    </td>
                  </tr>
                ) : (
                  profile.raceHistory.map((item, idx) => (
                    <tr key={`${item.raceSlug}-${idx}`} className="hover:bg-neutral-50">
                      <td className="px-4 py-3 text-xs text-neutral-500">
                        {new Date(item.startDate).toLocaleDateString('en-GB', {
                          day: '2-digit',
                          month: 'short',
                          year: 'numeric',
                        })}
                      </td>
                      <td className="px-4 py-3 font-semibold">
                        <Link
                          to={`/races/${item.raceSlug}`}
                          className="text-neutral-900 hover:text-[#FC4C02]"
                        >
                          {item.raceName}
                        </Link>
                      </td>
                      <td className="px-4 py-3 font-mono-time text-xs text-neutral-600">
                        {item.distanceLabel}
                      </td>
                      <td className="px-4 py-3 font-mono-time text-xs">
                        {item.overallRank ? (
                          <span className="font-bold text-neutral-900">#{item.overallRank}</span>
                        ) : (
                          <span className="uppercase text-neutral-400">{item.status}</span>
                        )}
                      </td>
                      <td className="px-4 py-3 text-right font-mono-time font-bold text-neutral-900">
                        {item.rankingMode === 'distance' && item.distanceAchievedKm != null ? (
                          <div>
                            <div>{Number(item.distanceAchievedKm).toFixed(2)} km</div>
                            <div className="text-[11px] font-normal text-neutral-500">
                              {item.lapsCompleted != null ? `${item.lapsCompleted} laps · ` : ''}
                              {item.finishTimeFormatted ?? '—'}
                            </div>
                          </div>
                        ) : (
                          item.finishTimeFormatted ?? '—'
                        )}
                      </td>
                      <td className="px-4 py-3 text-right font-mono-time text-xs text-neutral-600">
                        {item.pacePerKm ? `${item.pacePerKm} /km` : '—'}
                      </td>
                      <td className="px-3 py-3 text-right">
                        <div className="inline-flex items-center justify-end gap-1">
                          {isOwner && item.resultId && (
                            <button
                              type="button"
                              title="Not my result — unlink from profile"
                              disabled={busy}
                              onClick={() => void handleUnlinkResult(item.resultId!, item.raceName)}
                              className="rounded-lg p-1.5 text-neutral-400 transition hover:bg-red-50 hover:text-red-600 disabled:opacity-40"
                            >
                              <Unlink className="h-4 w-4" />
                            </button>
                          )}
                          {item.finishTimeFormatted && (
                            <button
                              type="button"
                              title="Share story card for this race"
                              onClick={() =>
                                setSharePayload({
                                  kind: 'race_finish',
                                  raceName: item.raceName,
                                  city: profile.city,
                                  dateIso: item.startDate,
                                  distanceLabel: item.distanceLabel,
                                  runnerName: profile.displayName,
                                  club: profile.club,
                                  finishTimeFormatted: item.finishTimeFormatted!,
                                  pacePerKm: item.pacePerKm,
                                  overallRank: item.overallRank,
                                  genderRank: item.genderRank,
                                  gender: profile.gender,
                                  category: item.category,
                                  shareUrl: `${window.location.origin}/races/${item.raceSlug}`,
                                })
                              }
                              className="rounded-lg p-1.5 text-neutral-400 transition hover:bg-neutral-100 hover:text-[#FC4C02]"
                            >
                              <Share2 className="h-4 w-4" />
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      </section>

      {showClaimModal && (
        <ClaimProfileModal
          profile={profile}
          stravaConfigured={Boolean(stravaStatus?.configured)}
          onClose={() => setShowClaimModal(false)}
          onClaimed={async (claimed) => {
            setProfile(claimed);
            setShowClaimModal(false);
            await refreshMe();
            setNotice('Profile verified and claimed! You can now edit your details and manage your PRs.');
          }}
          onRequestSubmitted={(updated) => {
            setProfile(updated);
            setShowClaimModal(false);
            setNotice('Verification request submitted for admin review.');
          }}
        />
      )}

      {showAddPr && (
        <AddPrModal
          slug={profile.slug}
          onClose={() => setShowAddPr(false)}
          onSaved={(updated) => {
            setProfile(updated);
            setShowAddPr(false);
            setNotice('Personal record saved.');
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

      {showRemovalModal && (
        <PrivacyRemovalModal
          profile={profile}
          onClose={() => setShowRemovalModal(false)}
          onSubmitted={() => {
            setShowRemovalModal(false);
            setNotice(
              'Your GDPR removal request has been recorded. An administrator will review and hide this profile shortly.'
            );
          }}
        />
      )}

      <StoryShareModal payload={sharePayload} onClose={() => setSharePayload(null)} />
    </div>
  );
}

function PbCard({ pb, onDelete }: { pb: RunnerPb; onDelete?: () => void }) {
  const badge =
    pb.verificationSource === 'official_race'
      ? {
          text: 'Official',
          cls: 'bg-emerald-50 text-[#15803D] ring-emerald-200',
        }
      : pb.verificationSource === 'strava'
        ? {
            text: 'Strava',
            cls: 'bg-orange-50 text-[#FC4C02] ring-orange-200',
          }
        : {
            text: 'Self-reported',
            cls: 'bg-neutral-100 text-neutral-600 ring-neutral-200',
          };

  return (
    <div className="flex flex-col justify-between rounded-2xl border border-neutral-200 bg-white p-4 shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
      <div>
        <div className="flex items-center justify-between gap-2">
          <span className="text-xs font-extrabold uppercase tracking-wider text-neutral-900">
            {pb.distanceLabel}
          </span>
          <span
            className={`inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[10px] font-bold ring-1 ${badge.cls}`}
          >
            {pb.verificationSource !== 'self_reported' && <ShieldCheck className="h-3 w-3" />}
            {badge.text}
          </span>
        </div>

        <div className="mt-2 font-mono-time text-2xl font-extrabold text-neutral-900">
          {pb.pbFormatted}
        </div>
        <div className="mt-0.5 font-mono-time text-xs font-semibold text-neutral-500">
          {pb.pbPacePerKm} /km
        </div>
      </div>

      <div className="mt-3 flex items-center justify-between gap-2 border-t border-neutral-100 pt-2.5 text-xs text-neutral-500">
        <span className="truncate" title={pb.raceName ?? ''}>
          {pb.raceName ?? new Date(pb.achievedOn).toLocaleDateString('en-GB')}
        </span>
        <div className="flex shrink-0 items-center gap-1.5">
          {pb.proofUrl && (
            <a
              href={pb.proofUrl}
              target="_blank"
              rel="noreferrer"
              title="Open verification link"
              className="text-[#FC4C02] hover:opacity-80"
            >
              <ExternalLink className="h-3.5 w-3.5" />
            </a>
          )}
          {onDelete && (
            <button
              type="button"
              onClick={onDelete}
              title="Delete PR"
              className="text-neutral-400 hover:text-red-600"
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
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-neutral-950/40 p-4 backdrop-blur-[2px]">
      <div className="w-full max-w-md rounded-2xl border border-neutral-200 bg-white p-6 shadow-xl">
        <div className="flex items-center justify-between">
          <h2 className="text-lg font-extrabold text-neutral-900">Add Personal Record</h2>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg p-1.5 text-neutral-400 hover:bg-neutral-100 hover:text-neutral-700"
          >
            <X className="h-5 w-5" />
          </button>
        </div>
        <p className="mt-1 text-xs text-neutral-500">
          Manually logged entries are marked <strong>Self-reported</strong>. Official race finishes
          and Strava GPS runs receive verified badges automatically.
        </p>

        <form onSubmit={handleSubmit} className="mt-4 space-y-3.5">
          {error && (
            <p className="rounded-xl border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-700">
              {error}
            </p>
          )}

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-semibold text-neutral-700">Distance</label>
              <select
                value={preset}
                onChange={(e) => handlePresetChange(e.target.value)}
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              >
                {PRESET_DISTANCES.map((d) => (
                  <option key={d.label} value={d.label}>
                    {d.label}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="text-xs font-semibold text-neutral-700">Time (MM:SS or HH:MM:SS)</label>
              <input
                required
                value={time}
                onChange={(e) => setTime(e.target.value)}
                placeholder="19:30 or 01:28:10"
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 font-mono-time text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-semibold text-neutral-700">Date achieved</label>
              <input
                type="date"
                required
                value={achievedDate}
                onChange={(e) => setAchievedDate(e.target.value)}
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-neutral-700">Event / Course</label>
              <input
                value={eventName}
                onChange={(e) => setEventName(e.target.value)}
                placeholder="Race or location"
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
          </div>

          <div>
            <label className="text-xs font-semibold text-neutral-700">Proof link (optional)</label>
            <input
              type="url"
              value={proofUrl}
              onChange={(e) => setProofUrl(e.target.value)}
              placeholder="https://www.strava.com/activities/..."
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
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-neutral-950/40 p-4 backdrop-blur-[2px]">
      <div className="w-full max-w-md rounded-2xl border border-neutral-200 bg-white p-6 shadow-xl">
        <div className="flex items-center justify-between">
          <h2 className="text-lg font-extrabold text-neutral-900">Edit Athlete Profile</h2>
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
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="text-xs font-semibold text-neutral-700">City</label>
              <input
                value={city}
                onChange={(e) => setCity(e.target.value)}
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
            <div>
              <label className="text-xs font-semibold text-neutral-700">Birth year</label>
              <input
                type="number"
                min={1920}
                max={2025}
                value={birthYear}
                onChange={(e) => setBirthYear(e.target.value)}
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
          </div>
          <div>
            <label className="text-xs font-semibold text-neutral-700">Running club</label>
            <input
              value={club}
              onChange={(e) => setClub(e.target.value)}
              className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
            />
          </div>
          <div>
            <label className="text-xs font-semibold text-neutral-700">Bio / Goal</label>
            <textarea
              rows={3}
              value={bio}
              onChange={(e) => setBio(e.target.value)}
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
              {busy ? 'Saving...' : 'Save changes'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}

function ClaimProfileModal({
  profile,
  stravaConfigured,
  onClose,
  onClaimed,
  onRequestSubmitted,
}: {
  profile: RunnerProfile;
  stravaConfigured: boolean;
  onClose: () => void;
  onClaimed: (claimed: RunnerProfile) => Promise<void>;
  onRequestSubmitted: (updated: RunnerProfile) => void;
}) {
  const hasRaceHistory = profile.raceHistory.length > 0;
  const hasOfficialBibs = profile.raceHistory.some(
    (h) => h.bibNumber !== null && h.bibNumber.trim() !== ''
  );
  const [method, setMethod] = useState<'gpx' | 'bib' | 'manual' | 'strava'>(
    hasRaceHistory ? 'gpx' : 'bib'
  );
  const [gpxFileName, setGpxFileName] = useState('');
  const [gpxContent, setGpxContent] = useState('');
  const [bibOrId, setBibOrId] = useState('');
  const [manualNote, setManualNote] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleGpxFileChange = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    setError(null);
    if (!file) {
      setGpxFileName('');
      setGpxContent('');
      return;
    }
    if (!file.name.toLowerCase().endsWith('.gpx')) {
      setError('Please select a .gpx file exported from Garmin, Coros, Suunto, Polar, Apple Watch, or Strava.');
      return;
    }
    if (file.size > 8 * 1024 * 1024) {
      setError('GPX file is larger than 8 MB.');
      return;
    }
    try {
      const text = await file.text();
      setGpxFileName(file.name);
      setGpxContent(text);
    } catch {
      setError('Could not read the selected GPX file.');
    }
  };

  const handleGpxSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!gpxContent) {
      setError('Choose a .gpx activity file from one of the races on this profile.');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const claimed = await api.claimRunnerWithGpx(profile.slug, gpxContent, gpxFileName);
      await onClaimed(claimed);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'GPX verification failed');
    } finally {
      setBusy(false);
    }
  };

  const handleBibSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const claimed = await api.claimRunner(profile.slug, hasOfficialBibs ? bibOrId : undefined);
      await onClaimed(claimed);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Verification failed');
    } finally {
      setBusy(false);
    }
  };

  const handleManualSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const updated = await api.submitManualClaimRequest(profile.slug, manualNote);
      onRequestSubmitted(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not submit request');
    } finally {
      setBusy(false);
    }
  };

  const handleStravaClaim = async () => {
    setBusy(true);
    setError(null);
    try {
      const { authorizeUrl } = await api.getStravaClaimUrl(profile.slug);
      window.location.href = authorizeUrl;
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not start Strava verification');
      setBusy(false);
    }
  };

  const tabs: Array<{ key: 'gpx' | 'bib' | 'manual' | 'strava'; label: string }> = [
    ...(hasRaceHistory ? [{ key: 'gpx' as const, label: 'Watch .GPX' }] : []),
    { key: 'bib', label: 'Bib / ID' },
    { key: 'manual', label: 'Review' },
    ...(stravaConfigured ? [{ key: 'strava' as const, label: 'Strava' }] : []),
  ];

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-neutral-950/40 p-4 backdrop-blur-[2px]">
      <div className="w-full max-w-md rounded-2xl border border-neutral-200 bg-white p-6 shadow-xl">
        <div className="flex items-start justify-between gap-3">
          <div>
            <h2 className="text-lg font-extrabold text-neutral-900">Verify &amp; Claim Profile</h2>
            <p className="mt-0.5 text-xs text-neutral-500">{profile.displayName}</p>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg p-1.5 text-neutral-400 hover:bg-neutral-100 hover:text-neutral-700"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        {/* Method Tabs */}
        <div
          className="mt-4 grid gap-1 rounded-xl bg-neutral-100 p-1"
          style={{ gridTemplateColumns: `repeat(${tabs.length}, minmax(0, 1fr))` }}
        >
          {tabs.map((t) => (
            <button
              key={t.key}
              type="button"
              onClick={() => {
                setMethod(t.key);
                setError(null);
              }}
              className={`rounded-lg py-1.5 text-xs font-bold transition ${
                method === t.key
                  ? 'bg-white text-neutral-900 shadow-xs'
                  : 'text-neutral-500 hover:text-neutral-800'
              }`}
            >
              {t.label}
            </button>
          ))}
        </div>

        {error && (
          <p className="mt-3 rounded-xl border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-700">
            {error}
          </p>
        )}

        {method === 'gpx' ? (
          <form onSubmit={handleGpxSubmit} className="mt-4 space-y-3.5">
            <p className="text-xs leading-relaxed text-neutral-600">
              Upload a <strong>.gpx</strong> file exported from your GPS watch (Garmin, Coros,
              Suunto, Polar, Apple Watch, or Strava) for any official race listed on this profile.
              RunHub checks the date, GPS distance, and finish time automatically.
            </p>

            <label className="flex cursor-pointer flex-col items-center justify-center rounded-xl border-2 border-dashed border-neutral-300 bg-neutral-50 px-4 py-5 text-center transition hover:border-[#FC4C02] hover:bg-orange-50/30">
              <Upload className="h-5 w-5 text-[#FC4C02]" />
              <span className="mt-2 text-xs font-bold text-neutral-900">
                {gpxFileName || 'Choose .gpx activity file'}
              </span>
              <span className="mt-0.5 text-[11px] text-neutral-500">
                Max 8 MB · Only GPS date, distance &amp; duration are verified
              </span>
              <input
                type="file"
                accept=".gpx,application/gpx+xml,text/xml"
                onChange={(e) => void handleGpxFileChange(e)}
                className="sr-only"
              />
            </label>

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
                disabled={busy || !gpxContent}
                className="rounded-xl bg-[#FC4C02] px-4 py-2 text-sm font-bold text-white hover:bg-[#E04300] disabled:opacity-60"
              >
                {busy ? 'Verifying GPX...' : 'Verify & claim'}
              </button>
            </div>
          </form>
        ) : method === 'bib' ? (
          <form onSubmit={handleBibSubmit} className="mt-4 space-y-3.5">
            {hasOfficialBibs ? (
              <div>
                <label className="text-xs font-semibold text-neutral-700">
                  Race bib or runner ID
                </label>
                <p className="mt-0.5 text-[11px] text-neutral-500">
                  Enter the bib number or runner ID from one of your official races on this
                  profile.
                </p>
                <input
                  required
                  value={bibOrId}
                  onChange={(e) => setBibOrId(e.target.value)}
                  placeholder="Race bib or runner ID"
                  className="mt-2 w-full rounded-xl border border-neutral-300 bg-white px-3.5 py-2.5 font-mono-time text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
                />
              </div>
            ) : (
              <p className="text-xs leading-relaxed text-neutral-600">
                No official race bibs are recorded on this profile yet. Confirm below to link it to
                your account.
              </p>
            )}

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
                {busy ? 'Verifying...' : 'Verify & claim'}
              </button>
            </div>
          </form>
        ) : method === 'manual' ? (
          <form onSubmit={handleManualSubmit} className="mt-4 space-y-3.5">
            <p className="text-xs leading-relaxed text-neutral-600">
              Don&apos;t have a GPS watch file or bib number handy? Send a short verification note
              (such as a link to your Strava/Garmin profile or race confirmation details) for an
              admin to review.
            </p>
            <div>
              <label className="text-xs font-semibold text-neutral-700">Verification details</label>
              <textarea
                required
                rows={3}
                maxLength={500}
                value={manualNote}
                onChange={(e) => setManualNote(e.target.value)}
                placeholder="Share a profile link or race details to confirm ownership"
                className="mt-1.5 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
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
                disabled={busy || profile.hasPendingClaimByCurrentUser}
                className="rounded-xl bg-[#FC4C02] px-4 py-2 text-sm font-bold text-white hover:bg-[#E04300] disabled:opacity-60"
              >
                {profile.hasPendingClaimByCurrentUser
                  ? 'Already requested'
                  : busy
                    ? 'Submitting...'
                    : 'Submit request'}
              </button>
            </div>
          </form>
        ) : (
          <div className="mt-4 space-y-4">
            <p className="text-xs leading-relaxed text-neutral-600">
              Connect your Strava account and RunHub will automatically verify a GPS-recorded run
              matching the date and distance of one of this runner&apos;s official races.
            </p>
            <button
              type="button"
              onClick={() => void handleStravaClaim()}
              disabled={busy}
              className="inline-flex w-full items-center justify-center gap-2 rounded-xl bg-[#FC4C02] py-2.5 text-sm font-bold text-white transition hover:bg-[#E04300] disabled:opacity-60"
            >
              <ShieldCheck className="h-4 w-4" />
              {busy ? 'Redirecting to Strava...' : 'Continue with Strava'}
            </button>
          </div>
        )}
      </div>
    </div>
  );
}

function PrivacyRemovalModal({
  profile,
  onClose,
  onSubmitted,
}: {
  profile: RunnerProfile;
  onClose: () => void;
  onSubmitted: () => void;
}) {
  const [requesterName, setRequesterName] = useState('');
  const [requesterEmail, setRequesterEmail] = useState('');
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await api.submitPrivacyRemovalRequest(profile.slug, {
        requesterName,
        requesterEmail,
        reason,
      });
      onSubmitted();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to submit GDPR removal request');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-neutral-950/40 p-4 backdrop-blur-[2px]">
      <div className="w-full max-w-md rounded-2xl border border-neutral-200 bg-white p-6 shadow-xl">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Shield className="h-5 w-5 text-[#FC4C02]" />
            <h2 className="text-lg font-extrabold text-neutral-900">Request Data Removal (GDPR)</h2>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg p-1.5 text-neutral-400 hover:bg-neutral-100 hover:text-neutral-700"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <p className="mt-2 text-xs leading-relaxed text-neutral-600">
          Are you <span className="font-bold text-neutral-900">{profile.displayName}</span>? You can
          object to processing and request hiding this profile under GDPR Art. 17 &amp; 21{' '}
          <span className="font-semibold text-neutral-800">without creating an account</span>. See
          our{' '}
          <Link to="/privacy" className="font-semibold text-[#FC4C02] hover:underline">
            Privacy Policy
          </Link>
          .
        </p>

        <form onSubmit={handleSubmit} className="mt-4 space-y-3.5">
          {error && (
            <p className="rounded-xl border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-700">
              {error}
            </p>
          )}
          <div>
            <label className="text-xs font-semibold text-neutral-700">Your full name</label>
            <input
              required
              maxLength={120}
              value={requesterName}
              onChange={(e) => setRequesterName(e.target.value)}
              placeholder={profile.displayName}
              className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
            />
          </div>
          <div>
            <label className="text-xs font-semibold text-neutral-700">Contact email</label>
            <input
              type="email"
              required
              maxLength={180}
              value={requesterEmail}
              onChange={(e) => setRequesterEmail(e.target.value)}
              placeholder="you@example.com"
              className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
            />
          </div>
          <div>
            <label className="text-xs font-semibold text-neutral-700">
              Reason or details <span className="font-normal text-neutral-400">(optional)</span>
            </label>
            <textarea
              rows={3}
              maxLength={1000}
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              placeholder="e.g. Please hide my name and race history from public display."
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
              {busy ? 'Submitting...' : 'Submit GDPR request'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
