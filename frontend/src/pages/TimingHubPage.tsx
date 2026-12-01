import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  ExternalLink,
  Loader2,
  Lock,
  Play,
  Power,
  Radio,
  RefreshCw,
  Shield,
  ShieldCheck,
  Upload,
  XCircle,
  Zap,
} from 'lucide-react';
import { ChangeEvent, FormEvent, useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { api } from '../api/client';
import { useAuth } from '../context/AuthContext';
import type {
  BackfillStatus,
  ClaimRequest,
  DataQualityAudit,
  ImportCsvResponse,
  LiveStanding,
  PrivacyRemovalRequest,
  RaceDetail,
  RaceSummary,
  SyncProvider,
  SyncRun,
  SyncSource,
} from '../types/api';

const SAMPLE_CSV = `bib,name,gender,birth_year,club,category,time,status
401,Стефан Илиев,M,1997,Begach,M20-29,00:18:14,finished
402,Nikolay Georgiev,M,1992,Plovdiv Runners,M30-39,00:19:05,finished
403,Виктория Атанасова,F,2000,SK Atlet Sofia,F20-29,00:21:12,finished`;

const SAMPLE_BFLA_CSV = `Номер;Име;Пол;Година;Клуб;Категория;Време
101;Иван Димитров;М;2004;СК Атлет;U23;14:32.45
102;Мария Петрова;Ж;2006;ЦСКА София;U20;16:48.12`;

export function TimingHubPage() {
  const [searchParams] = useSearchParams();
  const { user, openAuthModal } = useAuth();
  const canManageRaces = user?.role === 'admin' || user?.role === 'organizer';
  const [races, setRaces] = useState<RaceSummary[]>([]);
  const [selectedSlug, setSelectedSlug] = useState(searchParams.get('race') ?? '');
  const [raceDetail, setRaceDetail] = useState<RaceDetail | null>(null);
  const [tab, setTab] = useState<'auto' | 'live' | 'csv' | 'claims' | 'gdpr' | 'audit'>('auto');
  const [claimRequests, setClaimRequests] = useState<ClaimRequest[]>([]);
  const [claimStatusFilter, setClaimStatusFilter] = useState<'pending' | 'all'>('pending');
  const [claimFeedback, setClaimFeedback] = useState<string | null>(null);
  const [privacyRequests, setPrivacyRequests] = useState<PrivacyRemovalRequest[]>([]);
  const [privacyStatusFilter, setPrivacyStatusFilter] = useState<'pending' | 'all'>('pending');
  const [privacyFeedback, setPrivacyFeedback] = useState<string | null>(null);
  const [auditReport, setAuditReport] = useState<DataQualityAudit | null>(null);
  const [auditFilter, setAuditFilter] = useState<string>('all');
  const [auditLoading, setAuditLoading] = useState(false);

  const [providers, setProviders] = useState<SyncProvider[]>([]);
  const [syncSources, setSyncSources] = useState<SyncSource[]>([]);
  const [syncRuns, setSyncRuns] = useState<SyncRun[]>([]);
  const [newProviderKey, setNewProviderKey] = useState('5kmrun');
  const [newDistanceId, setNewDistanceId] = useState('');
  const [newSourceUrl, setNewSourceUrl] = useState('');
  const [newPollSeconds, setNewPollSeconds] = useState('300');
  const [syncFeedback, setSyncFeedback] = useState<string | null>(null);
  const [backfillStatus, setBackfillStatus] = useState<BackfillStatus | null>(null);

  const [checkpointId, setCheckpointId] = useState('');
  const [bibNumber, setBibNumber] = useState('703');
  const [elapsedTime, setElapsedTime] = useState('04:35:00');
  const [liveStandings, setLiveStandings] = useState<LiveStanding[]>([]);
  const [liveFeedback, setLiveFeedback] = useState<string | null>(null);

  const [csvDistanceId, setCsvDistanceId] = useState('');
  const [csvContent, setCsvContent] = useState(SAMPLE_CSV);
  const [importResult, setImportResult] = useState<ImportCsvResponse | null>(null);

  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const loadSyncData = async () => {
    try {
      const [prov, src, runs, claims, privReqs, bf] = await Promise.all([
        api.listSyncProviders(),
        api.listSyncSources(),
        api.listSyncRuns(15),
        api.listClaimRequests(claimStatusFilter),
        api.listPrivacyRemovalRequests(privacyStatusFilter),
        api.getBackfillStatus().catch(() => null),
      ]);
      setProviders(prov);
      setSyncSources(src);
      setSyncRuns(runs);
      setClaimRequests(claims);
      setPrivacyRequests(privReqs);
      if (bf) setBackfillStatus(bf);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load sync sources');
    }
  };

  useEffect(() => {
    if (!canManageRaces) return;
    void api
      .listClaimRequests(claimStatusFilter)
      .then(setClaimRequests)
      .catch(() => {});
  }, [canManageRaces, claimStatusFilter]);

  useEffect(() => {
    if (!canManageRaces) return;
    void api
      .listPrivacyRemovalRequests(privacyStatusFilter)
      .then(setPrivacyRequests)
      .catch(() => {});
  }, [canManageRaces, privacyStatusFilter]);

  const handleRunAudit = async () => {
    setAuditLoading(true);
    setError(null);
    try {
      setAuditReport(await api.getDataQualityAudit());
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Data quality audit failed');
    } finally {
      setAuditLoading(false);
    }
  };

  const handleReviewClaim = async (claimId: string, approve: boolean) => {
    setBusy(true);
    setError(null);
    setClaimFeedback(null);
    try {
      const updated = await api.reviewClaimRequest(claimId, approve);
      setClaimFeedback(
        approve
          ? `Approved claim for ${updated.runnerName} (${updated.requesterEmail}).`
          : `Rejected claim request for ${updated.runnerName}.`
      );
      setClaimRequests(await api.listClaimRequests(claimStatusFilter));
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to review claim request');
    } finally {
      setBusy(false);
    }
  };

  const handleReviewPrivacyRequest = async (requestId: string, approve: boolean) => {
    setBusy(true);
    setError(null);
    setPrivacyFeedback(null);
    try {
      const updated = await api.reviewPrivacyRemovalRequest(requestId, approve);
      setPrivacyFeedback(
        approve
          ? `Approved GDPR removal and hid profile for ${updated.runnerName}.`
          : `Rejected GDPR removal request for ${updated.runnerName}.`
      );
      setPrivacyRequests(await api.listPrivacyRemovalRequests(privacyStatusFilter));
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to review GDPR removal request');
    } finally {
      setBusy(false);
    }
  };

  const handleBackfillArchive = async () => {
    setBusy(true);
    setError(null);
    setSyncFeedback(null);
    try {
      const status = await api.backfillHistoricalArchive(4, 40, true);
      setBackfillStatus(status);
      setSyncFeedback(
        'Multi-year archive backfill (2022–2026) started in the background. You can watch live progress below or navigate freely.'
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Archive backfill failed');
    } finally {
      setBusy(false);
    }
  };

  useEffect(() => {
    if (!canManageRaces || !backfillStatus?.running) return;
    let active = true;
    const poll = setInterval(() => {
      void api
        .getBackfillStatus()
        .then(async (next) => {
          if (!active) return;
          setBackfillStatus(next);
          if (!next.running) {
            if (next.errorMessage) {
              setError(next.errorMessage);
            } else {
              setSyncFeedback(
                `3-year archive backfill complete: ${next.racesDiscovered} races scanned, ${next.finishersImported} new results imported.`
              );
            }
            await loadSyncData();
            const updatedRaces = await api.listRaces().catch(() => null);
            if (active && updatedRaces) setRaces(updatedRaces);
          }
        })
        .catch(() => {});
    }, 5000);
    return () => {
      active = false;
      clearInterval(poll);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [canManageRaces, backfillStatus?.running]);

  const handleCsvFileUpload = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      const text = await file.text();
      setCsvContent(text);
    } catch {
      setError('Could not read the selected CSV file.');
    }
  };

  useEffect(() => {
    if (!canManageRaces) return;
    const loadInitial = async () => {
      try {
        const list = await api.listRaces();
        setRaces(list);
        if (!selectedSlug && list.length > 0) {
          const liveRace = list.find((r) => r.status === 'live') ?? list[0];
          setSelectedSlug(liveRace.slug);
        }
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Failed to load races');
      }
      await loadSyncData();
    };
    void loadInitial();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [canManageRaces]);

  useEffect(() => {
    if (!canManageRaces || tab !== 'auto') return;
    const anyEnabled = syncSources.some((s) => s.enabled);
    if (!anyEnabled) return;

    const timer = setInterval(() => {
      void loadSyncData();
    }, 5000);
    return () => clearInterval(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [canManageRaces, tab, syncSources]);

  useEffect(() => {
    if (!canManageRaces || !selectedSlug) return;
    const loadDetail = async () => {
      setError(null);
      try {
        const detail = await api.getRaceDetail(selectedSlug);
        setRaceDetail(detail);
        if (detail.checkpoints.length > 0) {
          setCheckpointId(detail.checkpoints[Math.min(2, detail.checkpoints.length - 1)].id);
        } else {
          setCheckpointId('');
        }
        if (detail.distances.length > 0) {
          setCsvDistanceId(detail.distances[0].id);
          setNewDistanceId(detail.distances[0].id);
        }
        setLiveStandings(await api.getLiveStandings(selectedSlug));
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Failed to load race details');
      }
    };
    void loadDetail();
  }, [canManageRaces, selectedSlug]);

  const handleToggleSource = async (source: SyncSource) => {
    setBusy(true);
    setError(null);
    setSyncFeedback(null);
    try {
      await api.toggleSyncSource(source.id, !source.enabled);
      await loadSyncData();
      setSyncFeedback(
        !source.enabled
          ? `Auto-sync enabled for ${source.raceName} (every ${source.pollIntervalSeconds}s).`
          : `Auto-sync paused for ${source.raceName}.`
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to toggle sync source');
    } finally {
      setBusy(false);
    }
  };

  const handleRunSyncNow = async (source: SyncSource) => {
    setBusy(true);
    setError(null);
    setSyncFeedback(null);
    try {
      const run = await api.runSyncSource(source.id);
      await loadSyncData();
      if (selectedSlug === source.raceSlug) {
        setLiveStandings(await api.getLiveStandings(selectedSlug));
      }
      setSyncFeedback(`${run.status.toUpperCase()}: ${run.message ?? 'Sync finished'}`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Sync failed');
    } finally {
      setBusy(false);
    }
  };

  const handleCreateSyncSource = async (e: FormEvent) => {
    e.preventDefault();
    if (!newDistanceId) return;
    setBusy(true);
    setError(null);
    setSyncFeedback(null);
    try {
      await api.createSyncSource({
        raceDistanceId: newDistanceId,
        providerKey: newProviderKey,
        sourceUrl: newSourceUrl.trim() || undefined,
        enabled: true,
        pollIntervalSeconds: Number(newPollSeconds) || 300,
      });
      setNewSourceUrl('');
      await loadSyncData();
      setSyncFeedback('Automated feed source connected.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to connect source');
    } finally {
      setBusy(false);
    }
  };

  const handleRecordSplit = async (e: FormEvent) => {
    e.preventDefault();
    if (!selectedSlug || !checkpointId) return;
    setBusy(true);
    setError(null);
    setLiveFeedback(null);
    try {
      const updated = await api.recordSplit(selectedSlug, checkpointId, bibNumber, elapsedTime);
      setLiveStandings(updated);
      setLiveFeedback(`Split logged for bib #${bibNumber}.`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to record split');
    } finally {
      setBusy(false);
    }
  };

  const handleImportCsv = async (e: FormEvent) => {
    e.preventDefault();
    if (!selectedSlug || !csvDistanceId) return;
    setBusy(true);
    setError(null);
    setImportResult(null);
    try {
      const result = await api.importCsv(selectedSlug, csvDistanceId, csvContent);
      setImportResult(result);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'CSV import failed');
    } finally {
      setBusy(false);
    }
  };

  const handlePdfFileUpload = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file || !selectedSlug || !csvDistanceId) return;
    setBusy(true);
    setError(null);
    setImportResult(null);
    try {
      const result = await api.importPdf(selectedSlug, csvDistanceId, file);
      setImportResult(result);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'PDF import failed');
    } finally {
      setBusy(false);
    }
  };

  const selectedProvider = providers.find((p) => p.providerKey === newProviderKey);

  if (!canManageRaces) {
    return (
      <div className="mx-auto max-w-lg py-10">
        <div className="rounded-2xl border border-neutral-200 bg-white p-6 text-center shadow-[0_1px_2px_rgba(0,0,0,0.04)] sm:p-8">
          <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-2xl bg-neutral-100 text-neutral-700">
            <Lock className="h-5 w-5" />
          </div>
          <h1 className="mt-4 text-xl font-extrabold text-neutral-900">
            Organizer Studio Access Only
          </h1>
          <p className="mt-1.5 text-sm text-neutral-500">
            Live timing imports and race feed configuration are restricted to verified race organizers and RunHub administrators.
          </p>
          <div className="mt-5 flex flex-col justify-center gap-2 sm:flex-row">
            <Link
              to="/"
              className="inline-flex items-center justify-center rounded-xl bg-neutral-900 px-4 py-2.5 text-xs font-bold text-white transition hover:bg-neutral-800"
            >
              Back to Races
            </Link>
            {!user && (
              <button
                type="button"
                onClick={() => openAuthModal('login')}
                className="inline-flex items-center justify-center rounded-xl border border-neutral-200 bg-white px-4 py-2.5 text-xs font-bold text-neutral-700 transition hover:bg-neutral-50"
              >
                Sign in
              </button>
            )}
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-extrabold tracking-tight text-neutral-900 sm:text-[28px]">
          Organizer Studio
        </h1>
        <p className="mt-1 text-sm text-neutral-500">
          Connect automated race result feeds, tap live checkpoints from any phone, or upload CSV results.
        </p>
      </div>

      {/* Mode Switch + Race Selector */}
      <div className="flex flex-col gap-3 rounded-2xl border border-neutral-200 bg-white p-3 shadow-[0_1px_2px_rgba(0,0,0,0.04)] sm:flex-row sm:items-center sm:justify-between">
        <div className="flex flex-wrap gap-1 rounded-xl bg-neutral-100 p-1">
          <button
            type="button"
            onClick={() => setTab('auto')}
            className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-2 text-xs font-bold transition ${
              tab === 'auto' ? 'bg-white text-neutral-900 shadow-xs' : 'text-neutral-500 hover:text-neutral-900'
            }`}
          >
            <Zap className="h-3.5 w-3.5 text-[#FC4C02]" /> Auto-Sync Feeds
          </button>
          <button
            type="button"
            onClick={() => setTab('live')}
            className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-2 text-xs font-bold transition ${
              tab === 'live' ? 'bg-white text-neutral-900 shadow-xs' : 'text-neutral-500 hover:text-neutral-900'
            }`}
          >
            <Radio className="h-3.5 w-3.5 text-[#FC4C02]" /> Checkpoint Tapper
          </button>
          <button
            type="button"
            onClick={() => setTab('csv')}
            className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-2 text-xs font-bold transition ${
              tab === 'csv' ? 'bg-white text-neutral-900 shadow-xs' : 'text-neutral-500 hover:text-neutral-900'
            }`}
          >
            <Upload className="h-3.5 w-3.5 text-[#FC4C02]" /> CSV / PDF Upload
          </button>
          <button
            type="button"
            onClick={() => setTab('claims')}
            className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-2 text-xs font-bold transition ${
              tab === 'claims' ? 'bg-white text-neutral-900 shadow-xs' : 'text-neutral-500 hover:text-neutral-900'
            }`}
          >
            <ShieldCheck className="h-3.5 w-3.5 text-[#FC4C02]" /> Claim Queue
            {claimRequests.filter((c) => c.status === 'pending').length > 0 && (
              <span className="rounded-full bg-[#FC4C02] px-1.5 py-0.5 font-mono-time text-[10px] font-bold text-white">
                {claimRequests.filter((c) => c.status === 'pending').length}
              </span>
            )}
          </button>
          <button
            type="button"
            onClick={() => setTab('gdpr')}
            className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-2 text-xs font-bold transition ${
              tab === 'gdpr' ? 'bg-white text-neutral-900 shadow-xs' : 'text-neutral-500 hover:text-neutral-900'
            }`}
          >
            <Shield className="h-3.5 w-3.5 text-[#FC4C02]" /> GDPR Requests
            {privacyRequests.filter((r) => r.status === 'pending').length > 0 && (
              <span className="rounded-full bg-[#FC4C02] px-1.5 py-0.5 font-mono-time text-[10px] font-bold text-white">
                {privacyRequests.filter((r) => r.status === 'pending').length}
              </span>
            )}
          </button>
          <button
            type="button"
            onClick={() => {
              setTab('audit');
              if (!auditReport && !auditLoading) {
                void handleRunAudit();
              }
            }}
            className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-2 text-xs font-bold transition ${
              tab === 'audit' ? 'bg-white text-neutral-900 shadow-xs' : 'text-neutral-500 hover:text-neutral-900'
            }`}
          >
            <AlertTriangle className="h-3.5 w-3.5 text-[#FC4C02]" /> Data Audit
          </button>
        </div>

        <select
          value={selectedSlug}
          onChange={(e) => setSelectedSlug(e.target.value)}
          className="w-full rounded-xl border border-neutral-200 bg-[#F5F6F8] px-3 py-2 text-xs font-semibold text-neutral-900 outline-none focus:border-[#FC4C02] sm:max-w-xs"
        >
          {races.map((r) => (
            <option key={r.id} value={r.slug}>
              [{r.status.toUpperCase()}] {r.name}
            </option>
          ))}
        </select>
      </div>

      {error && (
        <div className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">
          {error}
        </div>
      )}

      {/* TAB 1: AUTO-SYNC FEEDS */}
      {tab === 'auto' && (
        <div className="space-y-6">
          {syncFeedback && (
            <div className="flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-xs font-medium text-emerald-800">
              <CheckCircle2 className="h-4 w-4 shrink-0 text-[#15803D]" />
              {syncFeedback}
            </div>
          )}

          {backfillStatus && (backfillStatus.running || backfillStatus.finishedAt) && (
            <div
              className={`rounded-2xl border p-4 shadow-[0_1px_2px_rgba(0,0,0,0.04)] ${
                backfillStatus.running
                  ? 'border-orange-200 bg-orange-50/50'
                  : backfillStatus.errorMessage
                    ? 'border-red-200 bg-red-50/60'
                    : 'border-emerald-200 bg-emerald-50/50'
              }`}
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  {backfillStatus.running ? (
                    <Loader2 className="h-4 w-4 animate-spin text-[#FC4C02]" />
                  ) : backfillStatus.errorMessage ? (
                    <XCircle className="h-4 w-4 text-red-600" />
                  ) : (
                    <CheckCircle2 className="h-4 w-4 text-[#15803D]" />
                  )}
                  <span className="text-xs font-extrabold uppercase tracking-wider text-neutral-900">
                    {backfillStatus.running
                      ? `Backfilling ${backfillStatus.yearsBack}-Year Archive`
                      : backfillStatus.errorMessage
                        ? 'Archive Backfill Stopped'
                        : `${backfillStatus.yearsBack}-Year Archive Backfill Complete`}
                  </span>
                </div>
                <div className="flex flex-wrap items-center gap-3 font-mono-time text-xs font-semibold text-neutral-700">
                  <span>
                    Sources: {backfillStatus.sourcesCompleted}/{backfillStatus.totalSources}
                  </span>
                  <span>Races: {backfillStatus.racesDiscovered}</span>
                  <span>New results: {backfillStatus.finishersImported.toLocaleString()}</span>
                </div>
              </div>

              {backfillStatus.currentSource && backfillStatus.running && (
                <p className="mt-1.5 text-xs font-medium text-neutral-600">
                  {backfillStatus.currentSource}
                </p>
              )}

              {backfillStatus.sourceSummaries.length > 0 && (
                <ul className="mt-2.5 space-y-1 border-t border-black/5 pt-2 text-[11px] text-neutral-600">
                  {backfillStatus.sourceSummaries.map((line, i) => (
                    <li key={i}>• {line}</li>
                  ))}
                </ul>
              )}
            </div>
          )}

          <div className="grid gap-6 lg:grid-cols-5">
            <div className="space-y-3 lg:col-span-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h2 className="text-xs font-bold uppercase tracking-wider text-neutral-500">
                  Connected Timing Feeds ({syncSources.length})
                </h2>
                <div className="flex flex-wrap items-center gap-2">
                  <button
                    type="button"
                    disabled={busy || Boolean(backfillStatus?.running)}
                    onClick={() => void handleBackfillArchive()}
                    className="inline-flex items-center gap-1.5 rounded-lg bg-[#FC4C02] px-2.5 py-1 text-xs font-bold text-white hover:bg-[#E04300] disabled:opacity-50"
                  >
                    {backfillStatus?.running ? (
                      <Loader2 className="h-3.5 w-3.5 animate-spin" />
                    ) : (
                      <Zap className="h-3.5 w-3.5" />
                    )}
                    {backfillStatus?.running
                      ? 'Backfill Running...'
                      : busy
                        ? 'Starting...'
                        : 'Backfill 3-Year Archive'}
                  </button>
                  <button
                    type="button"
                    onClick={() => void loadSyncData()}
                    className="inline-flex items-center gap-1.5 rounded-lg border border-neutral-200 bg-white px-2.5 py-1 text-xs font-semibold text-neutral-700 hover:bg-neutral-50"
                  >
                    <RefreshCw className="h-3.5 w-3.5" /> Refresh
                  </button>
                </div>
              </div>

              {syncSources.length === 0 ? (
                <div className="rounded-2xl border border-neutral-200 bg-white p-6 text-sm text-neutral-500">
                  No automated feeds connected yet.
                </div>
              ) : (
                <div className="space-y-2.5">
                  {syncSources.map((src) => (
                    <div
                      key={src.id}
                      className={`rounded-2xl border bg-white p-4 shadow-[0_1px_2px_rgba(0,0,0,0.04)] ${
                        src.enabled ? 'border-emerald-300' : 'border-neutral-200'
                      }`}
                    >
                      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
                        <div className="min-w-0">
                          <div className="flex flex-wrap items-center gap-2">
                            <Link
                              to={`/races/${src.raceSlug}`}
                              className="truncate text-sm font-bold text-neutral-900 hover:text-[#FC4C02]"
                            >
                              {src.raceName}
                            </Link>
                            <span className="rounded bg-neutral-100 px-2 py-0.5 text-[11px] font-semibold text-neutral-700">
                              {src.distanceLabel}
                            </span>
                            <span className="rounded bg-neutral-100 px-2 py-0.5 font-mono-time text-[11px] font-semibold text-neutral-600">
                              {src.providerKey}
                            </span>
                          </div>
                          <div className="mt-1 flex flex-wrap items-center gap-3 text-xs text-neutral-500">
                            <span className="inline-flex items-center gap-1">
                              <Clock className="h-3 w-3 text-neutral-400" />
                              Every {src.pollIntervalSeconds}s
                            </span>
                            <span>
                              Last sync:{' '}
                              {src.lastSyncedAt
                                ? new Date(src.lastSyncedAt).toLocaleTimeString('en-GB')
                                : 'Never'}
                            </span>
                          </div>
                        </div>

                        <div className="flex shrink-0 items-center gap-2">
                          <button
                            type="button"
                            onClick={() => void handleToggleSource(src)}
                            disabled={busy}
                            className={`inline-flex items-center gap-1.5 rounded-xl px-3 py-1.5 text-xs font-bold transition ${
                              src.enabled
                                ? 'bg-[#15803D] text-white'
                                : 'border border-neutral-200 bg-white text-neutral-700 hover:bg-neutral-50'
                            }`}
                          >
                            <Power className="h-3.5 w-3.5" />
                            {src.enabled ? 'Auto ON' : 'Auto OFF'}
                          </button>

                          <button
                            type="button"
                            onClick={() => void handleRunSyncNow(src)}
                            disabled={busy}
                            className="inline-flex items-center gap-1.5 rounded-xl bg-neutral-900 px-3 py-1.5 text-xs font-bold text-white hover:bg-neutral-800 disabled:opacity-50"
                          >
                            <Play className="h-3.5 w-3.5" />
                            Sync now
                          </button>
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>

            <form
              onSubmit={handleCreateSyncSource}
              className="space-y-3.5 rounded-2xl border border-neutral-200 bg-white p-5 shadow-[0_1px_2px_rgba(0,0,0,0.04)] lg:col-span-2"
            >
              <h2 className="text-base font-extrabold text-neutral-900">Connect Result Feed</h2>
              <p className="text-xs text-neutral-500">
                Link a 5kmrun event page or remote CSV export to sync results automatically.
              </p>

              <div>
                <label className="text-xs font-semibold text-neutral-700">Source type</label>
                <select
                  value={newProviderKey}
                  onChange={(e) => setNewProviderKey(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
                >
                  {providers.map((p) => (
                    <option key={p.providerKey} value={p.providerKey}>
                      {p.displayName}
                    </option>
                  ))}
                </select>
                {selectedProvider && (
                  <p className="mt-1 text-[11px] text-neutral-500">{selectedProvider.description}</p>
                )}
              </div>

              <div>
                <label className="text-xs font-semibold text-neutral-700">
                  Race distance ({raceDetail?.name})
                </label>
                <select
                  required
                  value={newDistanceId}
                  onChange={(e) => setNewDistanceId(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
                >
                  {raceDetail?.distances.map((d) => (
                    <option key={d.id} value={d.id}>
                      {d.label} ({d.distanceKm} km)
                    </option>
                  ))}
                </select>
              </div>

              {selectedProvider?.requiresSourceUrl && (
                <div>
                  <label className="text-xs font-semibold text-neutral-700">Feed URL</label>
                  <input
                    required
                    type="url"
                    value={newSourceUrl}
                    onChange={(e) => setNewSourceUrl(e.target.value)}
                    placeholder="https://app.5kmrun.bg/5kmrun/result/3425"
                    className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
                  />
                </div>
              )}

              <div>
                <label className="text-xs font-semibold text-neutral-700">
                  Check interval (seconds)
                </label>
                <input
                  type="number"
                  min={5}
                  required
                  value={newPollSeconds}
                  onChange={(e) => setNewPollSeconds(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 font-mono-time text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
                />
              </div>

              <button
                type="submit"
                disabled={busy || !newDistanceId}
                className="w-full rounded-xl bg-[#FC4C02] py-2.5 text-sm font-bold text-white transition hover:bg-[#E04300] disabled:opacity-50"
              >
                Save &amp; enable sync
              </button>
            </form>
          </div>

          {/* Recent Sync History */}
          <div className="overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
            <div className="flex items-center justify-between border-b border-neutral-200 px-4 py-3">
              <span className="text-sm font-bold text-neutral-900">Recent Sync Activity</span>
              <span className="text-xs text-neutral-500">Latest {syncRuns.length} runs</span>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="border-b border-neutral-200 bg-neutral-50 uppercase tracking-wider text-neutral-500">
                  <tr>
                    <th className="px-4 py-2.5">Time</th>
                    <th className="px-4 py-2.5">Race</th>
                    <th className="px-4 py-2.5">Mode</th>
                    <th className="px-4 py-2.5">Status</th>
                    <th className="px-4 py-2.5 text-right">Records</th>
                    <th className="px-4 py-2.5">Summary</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-neutral-100">
                  {syncRuns.length === 0 ? (
                    <tr>
                      <td colSpan={6} className="px-4 py-8 text-center text-neutral-500">
                        No sync runs recorded yet.
                      </td>
                    </tr>
                  ) : (
                    syncRuns.map((run) => (
                      <tr key={run.id} className="hover:bg-neutral-50">
                        <td className="whitespace-nowrap px-4 py-2.5 font-mono-time text-neutral-500">
                          {new Date(run.startedAt).toLocaleTimeString('en-GB')}
                        </td>
                        <td className="px-4 py-2.5 font-semibold text-neutral-900">
                          <Link to={`/races/${run.raceSlug}`} className="hover:text-[#FC4C02]">
                            {run.raceName}
                          </Link>
                        </td>
                        <td className="px-4 py-2.5 uppercase text-neutral-500">{run.triggerType}</td>
                        <td className="px-4 py-2.5">
                          <span
                            className={`rounded-full px-2 py-0.5 font-bold uppercase ${
                              run.status === 'success'
                                ? 'bg-emerald-50 text-[#15803D]'
                                : run.status === 'failed'
                                  ? 'bg-red-50 text-[#DC2626]'
                                  : 'bg-neutral-100 text-neutral-600'
                            }`}
                          >
                            {run.status}
                          </span>
                        </td>
                        <td className="px-4 py-2.5 text-right font-mono-time font-bold text-neutral-900">
                          {run.recordsProcessed}
                        </td>
                        <td className="px-4 py-2.5 text-neutral-600">{run.message ?? '—'}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {/* TAB 2: DIY CHECKPOINT TAPPER */}
      {tab === 'live' && (
        <div className="grid gap-6 lg:grid-cols-5">
          <form
            onSubmit={handleRecordSplit}
            className="space-y-4 rounded-2xl border border-neutral-200 bg-white p-5 shadow-[0_1px_2px_rgba(0,0,0,0.04)] lg:col-span-2"
          >
            <h2 className="text-base font-extrabold text-neutral-900">Log Checkpoint Split</h2>
            <p className="text-xs text-neutral-500">
              For races without RFID mats: enter a runner&apos;s bib number as they pass a checkpoint.
            </p>

            {liveFeedback && (
              <div className="flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-3 py-2 text-xs font-semibold text-[#15803D]">
                <CheckCircle2 className="h-4 w-4 shrink-0" />
                {liveFeedback}
              </div>
            )}

            <div>
              <label className="text-xs font-semibold text-neutral-700">Checkpoint</label>
              <select
                required
                value={checkpointId}
                onChange={(e) => setCheckpointId(e.target.value)}
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2.5 text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              >
                {raceDetail?.checkpoints.length === 0 && (
                  <option value="">No checkpoints configured</option>
                )}
                {raceDetail?.checkpoints.map((cp) => (
                  <option key={cp.id} value={cp.id}>
                    #{cp.orderIndex} {cp.name} ({cp.distanceKm} km)
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label className="text-xs font-semibold text-neutral-700">Bib number</label>
              <input
                required
                value={bibNumber}
                onChange={(e) => setBibNumber(e.target.value)}
                placeholder="Bib number"
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2.5 font-mono-time text-base text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>

            <div>
              <label className="text-xs font-semibold text-neutral-700">
                Elapsed time (HH:MM:SS — optional)
              </label>
              <input
                value={elapsedTime}
                onChange={(e) => setElapsedTime(e.target.value)}
                placeholder="HH:MM:SS"
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2.5 font-mono-time text-sm text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>

            <button
              type="submit"
              disabled={busy || !checkpointId}
              className="w-full rounded-xl bg-[#FC4C02] py-3 text-sm font-bold text-white transition hover:bg-[#E04300] disabled:opacity-50"
            >
              {busy ? 'Recording...' : 'Record split'}
            </button>
          </form>

          <div className="overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)] lg:col-span-3">
            <div className="border-b border-neutral-200 px-4 py-3 text-sm font-bold text-neutral-900">
              Current Live Standings
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-neutral-200 bg-neutral-50 text-xs uppercase text-neutral-500">
                  <tr>
                    <th className="px-4 py-2.5">#</th>
                    <th className="px-4 py-2.5">Bib</th>
                    <th className="px-4 py-2.5">Runner</th>
                    <th className="px-4 py-2.5">Checkpoint</th>
                    <th className="px-4 py-2.5 text-right">Elapsed</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-neutral-100">
                  {liveStandings.length === 0 ? (
                    <tr>
                      <td colSpan={5} className="px-4 py-8 text-center text-neutral-500">
                        No live splits for this race yet.
                      </td>
                    </tr>
                  ) : (
                    liveStandings.map((s) => (
                      <tr key={`${s.bibNumber}-${s.liveRank}`}>
                        <td className="px-4 py-2.5 font-mono-time font-bold text-[#FC4C02]">
                          {s.liveRank}
                        </td>
                        <td className="px-4 py-2.5 font-mono-time text-neutral-500">#{s.bibNumber}</td>
                        <td className="px-4 py-2.5 font-semibold text-neutral-900">
                          {s.runnerName}
                        </td>
                        <td className="px-4 py-2.5 text-xs text-neutral-600">
                          {s.lastCheckpointName} ({s.lastCheckpointKm} km)
                        </td>
                        <td className="px-4 py-2.5 text-right font-mono-time font-bold text-neutral-900">
                          {s.elapsedFormatted}
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {/* TAB 3: CSV UPLOAD */}
      {tab === 'csv' && (
        <form
          onSubmit={handleImportCsv}
          className="space-y-4 rounded-2xl border border-neutral-200 bg-white p-6 shadow-[0_1px_2px_rgba(0,0,0,0.04)]"
        >
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="text-base font-extrabold text-neutral-900">Upload Race Results (CSV or PDF)</h2>
              <p className="text-xs text-neutral-500">
                Upload an official <code>.pdf</code> results protocol directly, or paste/upload <code>.csv</code> columns: <code>bib,name,gender,birth_year,club,category,time,status</code>
              </p>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <label className="inline-flex cursor-pointer items-center gap-1.5 rounded-lg bg-[#FC4C02] px-3 py-1.5 text-xs font-bold text-white transition hover:bg-[#E04300]">
                <Upload className="h-3.5 w-3.5" />
                {busy ? 'Importing...' : 'Import PDF Results'}
                <input
                  type="file"
                  accept=".pdf,application/pdf"
                  disabled={busy || !csvDistanceId}
                  onChange={(e) => void handlePdfFileUpload(e)}
                  className="hidden"
                />
              </label>
              <button
                type="button"
                onClick={() => setCsvContent(SAMPLE_CSV)}
                className="rounded-lg border border-neutral-200 bg-neutral-50 px-3 py-1.5 text-xs font-semibold text-neutral-700 hover:bg-neutral-100"
              >
                Load sample CSV
              </button>
            </div>
          </div>

          {importResult && (
            <div className="flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800">
              <CheckCircle2 className="h-5 w-5 shrink-0 text-[#15803D]" />
              Imported <strong>{importResult.rowsProcessed}</strong> rows (
              {importResult.runnersCreated} new athlete profiles created).
            </div>
          )}

          <div>
            <label className="text-xs font-semibold text-neutral-700">Target distance</label>
            <select
              required
              value={csvDistanceId}
              onChange={(e) => setCsvDistanceId(e.target.value)}
              className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3 py-2 text-sm text-neutral-900 outline-none focus:border-[#FC4C02] sm:max-w-xs"
            >
              {raceDetail?.distances.map((d) => (
                <option key={d.id} value={d.id}>
                  {d.label} ({d.distanceKm} km)
                </option>
              ))}
            </select>
          </div>

          <div>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <label className="text-xs font-semibold text-neutral-700">
                CSV / TSV content (supports comma, semicolon &amp; Bulgarian БФЛА headers)
              </label>
              <div className="flex flex-wrap items-center gap-1.5">
                <button
                  type="button"
                  onClick={() => setCsvContent(SAMPLE_CSV)}
                  className="rounded-lg border border-neutral-200 bg-white px-2 py-1 text-[11px] font-semibold text-neutral-600 hover:bg-neutral-50"
                >
                  Road/Trail sample
                </button>
                <button
                  type="button"
                  onClick={() => setCsvContent(SAMPLE_BFLA_CSV)}
                  className="rounded-lg border border-neutral-200 bg-white px-2 py-1 text-[11px] font-semibold text-neutral-600 hover:bg-neutral-50"
                >
                  БФЛА Track/XC sample
                </button>
                <label className="cursor-pointer rounded-lg border border-neutral-200 bg-neutral-50 px-2 py-1 text-[11px] font-bold text-neutral-800 hover:bg-neutral-100">
                  Upload file
                  <input
                    type="file"
                    accept=".csv,.tsv,.txt"
                    onChange={(e) => void handleCsvFileUpload(e)}
                    className="sr-only"
                  />
                </label>
              </div>
            </div>
            <textarea
              rows={7}
              required
              value={csvContent}
              onChange={(e) => setCsvContent(e.target.value)}
              className="mt-1.5 w-full rounded-xl border border-neutral-300 bg-neutral-50 p-3 font-mono-time text-xs text-neutral-900 outline-none focus:border-[#FC4C02] focus:bg-white"
            />
          </div>

          <button
            type="submit"
            disabled={busy || !csvDistanceId}
            className="rounded-xl bg-[#FC4C02] px-5 py-2.5 text-sm font-bold text-white hover:bg-[#E04300] disabled:opacity-50"
          >
            {busy ? 'Importing...' : 'Import results'}
          </button>
        </form>
      )}

      {tab === 'claims' && (
        <div className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="text-base font-extrabold text-neutral-900">
                Profile Claim Verification Queue
              </h2>
              <p className="text-xs text-neutral-500">
                Approve or reject manual athlete profile claim requests and audit verified claims.
              </p>
            </div>
            <div className="inline-flex rounded-xl bg-neutral-100 p-1">
              {(['pending', 'all'] as const).map((st) => (
                <button
                  key={st}
                  type="button"
                  onClick={() => setClaimStatusFilter(st)}
                  className={`rounded-lg px-3 py-1.5 text-xs font-bold capitalize transition ${
                    claimStatusFilter === st
                      ? 'bg-white text-neutral-900 shadow-xs'
                      : 'text-neutral-500 hover:text-neutral-900'
                  }`}
                >
                  {st}
                </button>
              ))}
            </div>
          </div>

          {claimFeedback && (
            <div className="flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-2.5 text-xs font-medium text-emerald-800">
              <CheckCircle2 className="h-4 w-4 shrink-0 text-[#15803D]" />
              {claimFeedback}
            </div>
          )}

          <div className="divide-y divide-neutral-100 overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
            {claimRequests.length === 0 ? (
              <div className="px-4 py-10 text-center text-sm text-neutral-500">
                No {claimStatusFilter === 'pending' ? 'pending ' : ''}claim requests right now.
              </div>
            ) : (
              claimRequests.map((req) => (
                <div
                  key={req.id}
                  className="flex flex-col gap-3 p-4 sm:flex-row sm:items-center sm:justify-between"
                >
                  <div className="min-w-0 space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <Link
                        to={`/runners/${req.runnerSlug}`}
                        className="text-sm font-extrabold text-neutral-900 hover:text-[#FC4C02]"
                      >
                        {req.runnerName}
                      </Link>
                      <span className="rounded-full bg-neutral-100 px-2 py-0.5 text-[10px] font-bold uppercase text-neutral-600">
                        {req.method.replace('_', ' ')}
                      </span>
                      <span
                        className={`rounded-full px-2 py-0.5 text-[10px] font-bold uppercase ${
                          req.status === 'approved'
                            ? 'bg-emerald-50 text-[#15803D]'
                            : req.status === 'rejected'
                              ? 'bg-red-50 text-red-700'
                              : 'bg-amber-50 text-[#B45309]'
                        }`}
                      >
                        {req.status}
                      </span>
                    </div>
                    <div className="text-xs text-neutral-500">
                      Requested by <span className="font-semibold text-neutral-800">{req.requesterDisplayName}</span>{' '}
                      ({req.requesterEmail}) · {new Date(req.createdAt).toLocaleString('en-GB')}
                    </div>
                    {req.proofSummary && (
                      <p className="rounded-lg bg-neutral-50 px-3 py-2 text-xs text-neutral-700">
                        {req.proofSummary}
                      </p>
                    )}
                  </div>

                  {req.status === 'pending' && (
                    <div className="flex shrink-0 items-center gap-2">
                      <button
                        type="button"
                        disabled={busy}
                        onClick={() => void handleReviewClaim(req.id, true)}
                        className="inline-flex items-center gap-1 rounded-xl bg-emerald-600 px-3 py-2 text-xs font-bold text-white hover:bg-emerald-700 disabled:opacity-50"
                      >
                        <CheckCircle2 className="h-3.5 w-3.5" /> Approve
                      </button>
                      <button
                        type="button"
                        disabled={busy}
                        onClick={() => void handleReviewClaim(req.id, false)}
                        className="inline-flex items-center gap-1 rounded-xl border border-red-200 bg-white px-3 py-2 text-xs font-bold text-red-700 hover:bg-red-50 disabled:opacity-50"
                      >
                        <XCircle className="h-3.5 w-3.5" /> Reject
                      </button>
                    </div>
                  )}
                </div>
              ))
            )}
          </div>
        </div>
      )}

      {tab === 'gdpr' && (
        <div className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="text-base font-extrabold text-neutral-900">
                GDPR Removal &amp; Opt-Out Requests
              </h2>
              <p className="text-xs text-neutral-500">
                Public Art. 17 &amp; 21 data removal requests submitted without requiring a user account.
              </p>
            </div>
            <div className="inline-flex rounded-xl bg-neutral-100 p-1">
              {(['pending', 'all'] as const).map((st) => (
                <button
                  key={st}
                  type="button"
                  onClick={() => setPrivacyStatusFilter(st)}
                  className={`rounded-lg px-3 py-1.5 text-xs font-bold capitalize transition ${
                    privacyStatusFilter === st
                      ? 'bg-white text-neutral-900 shadow-xs'
                      : 'text-neutral-500 hover:text-neutral-900'
                  }`}
                >
                  {st}
                </button>
              ))}
            </div>
          </div>

          {privacyFeedback && (
            <div className="flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-2.5 text-xs font-medium text-emerald-800">
              <CheckCircle2 className="h-4 w-4 shrink-0 text-[#15803D]" />
              {privacyFeedback}
            </div>
          )}

          <div className="divide-y divide-neutral-100 overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
            {privacyRequests.length === 0 ? (
              <div className="px-4 py-10 text-center text-sm text-neutral-500">
                No {privacyStatusFilter === 'pending' ? 'pending ' : ''}GDPR removal requests right now.
              </div>
            ) : (
              privacyRequests.map((req) => (
                <div
                  key={req.id}
                  className="flex flex-col gap-3 p-4 sm:flex-row sm:items-center sm:justify-between"
                >
                  <div className="min-w-0 space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <Link
                        to={`/runners/${req.runnerSlug}`}
                        className="text-sm font-extrabold text-neutral-900 hover:text-[#FC4C02]"
                      >
                        {req.runnerName}
                      </Link>
                      <span
                        className={`rounded-full px-2 py-0.5 text-[10px] font-bold uppercase ${
                          req.status === 'approved'
                            ? 'bg-emerald-50 text-[#15803D]'
                            : req.status === 'rejected'
                              ? 'bg-red-50 text-red-700'
                              : 'bg-amber-50 text-[#B45309]'
                        }`}
                      >
                        {req.status}
                      </span>
                    </div>
                    <div className="text-xs text-neutral-500">
                      Requested by <span className="font-semibold text-neutral-800">{req.requesterName}</span>{' '}
                      ({req.requesterEmail}) · {new Date(req.createdAt).toLocaleString('en-GB')}
                    </div>
                    {req.reason && (
                      <p className="rounded-lg bg-neutral-50 px-3 py-2 text-xs text-neutral-700">
                        {req.reason}
                      </p>
                    )}
                  </div>

                  {req.status === 'pending' && (
                    <div className="flex shrink-0 items-center gap-2">
                      <button
                        type="button"
                        disabled={busy}
                        onClick={() => void handleReviewPrivacyRequest(req.id, true)}
                        className="inline-flex items-center gap-1 rounded-xl bg-emerald-600 px-3 py-2 text-xs font-bold text-white hover:bg-emerald-700 disabled:opacity-50"
                      >
                        <CheckCircle2 className="h-3.5 w-3.5" /> Approve &amp; Hide
                      </button>
                      <button
                        type="button"
                        disabled={busy}
                        onClick={() => void handleReviewPrivacyRequest(req.id, false)}
                        className="inline-flex items-center gap-1 rounded-xl border border-red-200 bg-white px-3 py-2 text-xs font-bold text-red-700 hover:bg-red-50 disabled:opacity-50"
                      >
                        <XCircle className="h-3.5 w-3.5" /> Reject
                      </button>
                    </div>
                  )}
                </div>
              ))
            )}
          </div>
        </div>
      )}

      {tab === 'audit' && (
        <div className="space-y-4 rounded-2xl border border-neutral-200 bg-white p-5 shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
          <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <h2 className="text-base font-extrabold text-neutral-900">Data Quality Audit</h2>
              <p className="mt-0.5 text-xs text-neutral-500">
                Scans every race in PostgreSQL for impossible paces, mixed distances / DNF splits, duplicate same-day editions, and empty completed races.
              </p>
            </div>
            <button
              type="button"
              disabled={auditLoading}
              onClick={() => void handleRunAudit()}
              className="inline-flex shrink-0 items-center justify-center gap-1.5 rounded-xl bg-neutral-900 px-3.5 py-2 text-xs font-bold text-white transition hover:bg-neutral-800 disabled:opacity-50"
            >
              {auditLoading ? (
                <Loader2 className="h-3.5 w-3.5 animate-spin text-[#FC4C02]" />
              ) : (
                <RefreshCw className="h-3.5 w-3.5 text-[#FC4C02]" />
              )}
              {auditLoading ? 'Scanning...' : 'Run Audit'}
            </button>
          </div>

          {auditReport && (
            <>
              <div className="flex flex-wrap gap-1.5">
                {[
                  { key: 'all', label: `All (${auditReport.totalIssues})` },
                  { key: 'fast_pace', label: `Fast Pace (${auditReport.fastPaceCount})` },
                  { key: 'mixed_spread', label: `Mixed / DNF (${auditReport.mixedSpreadCount})` },
                  { key: 'duplicate_edition', label: `Duplicates (${auditReport.duplicateEditionCount})` },
                  { key: 'slow_pace', label: `Slow Pace (${auditReport.slowPaceCount})` },
                  { key: 'empty_completed', label: `Empty (${auditReport.emptyCompletedCount})` },
                ].map((pill) => (
                  <button
                    key={pill.key}
                    type="button"
                    onClick={() => setAuditFilter(pill.key)}
                    className={`rounded-full px-3 py-1 text-xs font-semibold transition ${
                      auditFilter === pill.key
                        ? 'bg-neutral-900 text-white'
                        : 'bg-neutral-100 text-neutral-600 hover:text-neutral-900'
                    }`}
                  >
                    {pill.label}
                  </button>
                ))}
              </div>

              <div className="divide-y divide-neutral-100 overflow-hidden rounded-xl border border-neutral-200">
                {auditReport.issues.filter((i) => auditFilter === 'all' || i.category === auditFilter).length === 0 ? (
                  <div className="flex items-center justify-center gap-2 px-4 py-8 text-sm font-semibold text-emerald-700">
                    <CheckCircle2 className="h-4 w-4" /> No anomalies flagged in this category!
                  </div>
                ) : (
                  auditReport.issues
                    .filter((i) => auditFilter === 'all' || i.category === auditFilter)
                    .map((issue, idx) => (
                      <div
                        key={`${issue.raceSlug}-${issue.distanceLabel}-${issue.category}-${idx}`}
                        className="flex flex-col gap-2 px-4 py-3 sm:flex-row sm:items-center sm:justify-between"
                      >
                        <div className="min-w-0">
                          <div className="flex flex-wrap items-center gap-2">
                            <span
                              className={`rounded-full px-2 py-0.5 text-[10px] font-bold uppercase ${
                                issue.severity === 'high'
                                  ? 'bg-red-50 text-red-700 ring-1 ring-red-200'
                                  : issue.severity === 'medium'
                                    ? 'bg-amber-50 text-[#B45309] ring-1 ring-amber-200'
                                    : 'bg-neutral-100 text-neutral-600'
                              }`}
                            >
                              {issue.category.replace('_', ' ')}
                            </span>
                            <Link
                              to={`/races/${issue.raceSlug}`}
                              className="inline-flex items-center gap-1 text-sm font-bold text-neutral-900 hover:text-[#FC4C02]"
                            >
                              {issue.raceName}
                              <ExternalLink className="h-3 w-3 text-neutral-400" />
                            </Link>
                            {issue.distanceLabel !== '—' && (
                              <span className="rounded bg-neutral-100 px-1.5 py-0.5 font-mono-time text-[11px] font-semibold text-neutral-700">
                                {issue.distanceLabel}
                              </span>
                            )}
                          </div>
                          <div className="mt-1 font-mono-time text-xs text-neutral-600">
                            {issue.detail}
                            {issue.finishersCount > 0 ? ` · ${issue.finishersCount} finishers` : ''}
                          </div>
                        </div>
                      </div>
                    ))
                )}
              </div>
            </>
          )}
        </div>
      )}
    </div>
  );
}
